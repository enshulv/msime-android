package app.msime.android.upgrade

import android.content.SharedPreferences
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.AppModeRepository
import app.msime.android.data.CustomTranslations
import app.msime.android.data.custom.helpcodeTables
import app.msime.android.data.legacySourceMark
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.RecentItems
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.boundedJson
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinLibrary
import java.io.File
import org.json.JSONException
import org.json.JSONObject

private const val TABLES_LEFT_TO_PACKS = "phrase_tables_left_to_packs"
private const val TABLES_UNSORTED = "phrase_tables_unsorted"
private val SUPERSEDED_BY_PACKS = setOf(NoteKind.DISABLED_PHRASES, NoteKind.PHRASE_POSITIONS)
private const val RENAMED_SKINS = "renamed_skins"
private const val SKINS_REFUSED_BY_LIBRARY = "skins_refused_by_library"
private val NETWORK_KEYS = setOf(
    SettingKeys.SyncWebdavUrl.STORAGE,
    SettingKeys.SyncWebdavUsername.STORAGE,
    SettingKeys.SyncBackend.STORAGE
)
private const val GLOBAL_MODE = "global"
private const val LANGUAGE_CHOICE_ADOPTED = "language_choice_adopted"
internal const val HELPCODE_COPIES_SETTLED = "helpcode_copies_settled"

internal fun appSkins(files: File) = SkinLibrary(File(files, SkinLibrary.DIRECTORY))

internal class LegacyTakes(
    private val files: File,
    private val legacy: LegacyData,
    private val scratch: UpgradeScratch,
    private val settings: SharedPreferences,
    private val state: SharedPreferences,
    private val progress: UpgradeProgress,
    private val notes: UpgradeNotes,
    private val into: ImportedSettings,
    private val secrets: SecretSaver,
    private val history: () -> ClipboardHistory,
    private val statisticsStore: () -> StatisticsStore,
    private val released: (String) -> Map<String, *>,
    private val layoutName: String,
    private val skinNames: SkinNames,
    private val factoryPhrases: Set<String>,
    private val readDictionary: DictionaryReader
) {
    fun importSettings() {
        if (!legacy.present() && progress.done(Category.SETTINGS)) {
            listOf(Category.SKINS, Category.SKIN_CHOICES).filterNot(progress::done).forEach(progress::finish)
        }
        if (progress.noLegacyData() || progress.done(Category.SETTINGS)) return
        if (!legacy.present()) {
            progress.recordNoLegacyData()
            return
        }
        try {
            val preferences = legacy.preferences()
            val device = readOr(Note(NoteKind.BROKEN_DEVICE_SETTINGS), legacy::androidSettings)
            val sounds = readOr(Note(NoteKind.BROKEN_FILE, "keyboard-feedback.json"), legacy::feedback)
            val old = translateSettings(
                preferences,
                device ?: JSONObject(),
                sounds ?: JSONObject(),
                legacy.translations.isFile
            )
            val layout = customLayoutText(preferences, layoutName)
            if (layout != null) {
                writeCustomLayout(files, layout)
                if (customLayoutNeedsEditing(files)) notes.note(Note(NoteKind.LAYOUT_NEEDS_EDITING))
            }
            val disk = oldWebdav(preferences).firstOrNull()
            val taken = disk != null && !settings.contains(SettingKeys.SyncWebdavUrl.STORAGE)
            val values = if (taken) old.values else old.values - NETWORK_KEYS
            val chosenSince = into.reopen()
            val privacy = if (device == null) {
                CLOSED_PRIVACY.filterKeys { !settings.contains(it) }
            } else {
                old.privacy - chosenSince
            }
            into.writeSettings(values, privacy)
            if (taken) notes.note(Note(NoteKind.WEBDAV_REMOTE))
            val unused = oldWebdav(preferences).size - if (into.holds(disk)) 1 else 0
            if (unused > 0) notes.list(listOf(Note(NoteKind.WEBDAV_UNUSED, unused)))
            notes.record(old.unsupported)
            progress.finish(Category.SETTINGS)
        } catch (error: Throwable) {
            into.closePrivacyAfterFailure()
            progress.fail(Category.SETTINGS, error.javaClass.simpleName)
        }
    }

    private fun readOr(broken: Note, read: () -> JSONObject): JSONObject? = try {
        read()
    } catch (error: JSONException) {
        notes.list(listOf(broken))
        null
    }

    fun importUsage(released: (String) -> Map<String, *>, recents: RecentItems, modes: AppModeRepository) {
        if (!legacy.present()) return
        progress.once(Category.RECENTS) {
            for ((kind, name) in listOf("emoji" to "android-emoji-recents", "symbol" to "android-symbol-recents")) {
                (released(name)["items"] as? String)?.let { recents.adopt(kind, recentItems(it)) }
            }
            check(recents.persist())
        }
        progress.once(Category.APP_MODES) {
            val stored = released("android-input-modes")
            check(modes.adopt(appModes(stored)))
            val everywhere = stored[GLOBAL_MODE] as? Boolean
            if (everywhere != null && legacy.preferences().text("ime_mode_scope", "app") == GLOBAL_MODE) {
                val values = mapOf(SettingsStore.K_ENGLISH_MODE to everywhere, LANGUAGE_CHOICE_ADOPTED to true)
                check(into.write(values, emptyMap()))
            }
        }
    }

    fun settleHelpcodeCopies() {
        val waiting = listOf(Category.SETTINGS, Category.HELPCODES, Category.PACKS).any { !progress.done(it) }
        if (waiting || state.getBoolean(HELPCODE_COPIES_SETTLED, false)) return
        val chosenThere = if (legacy.present()) chosenHelpcodePacks(legacy) ?: return else emptySet()
        val inUse = chosenThere.map { CustomSchemeChoice.PREFIX + it } + listOfNotNull(
            settings.getString(SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE, null),
            settings.getString(SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE, null)
        )
        runCatching { dropSpareHelpcodeCopies(files, legacy.helpcodes, inUse.toSet()) }
            .onSuccess { state.edit().putBoolean(HELPCODE_COPIES_SETTLED, true).commit() }
    }

    fun bringClipboard() {
        val held = notes.listed().filter { NoteKind.of(it) == NoteKind.CLIPBOARD_WITHHELD }
        if (held.isEmpty() || !legacy.clipboard.isFile) return
        into.adoptClipboard(clipboardEntries(legacy.clipboard.readText()))
        if (!history().persist()) return
        notes.unlist(held.toSet())
    }

    fun listLeftBehind() {
        notes.unlist(notes.listed().filter { NoteKind.of(it) == NoteKind.COLLECTIONS }.toSet())
        notes.list(LeftBehind(legacy, files, scratch.directory, released).items())
        if (legacy.readable()) notes.unlist(setOf(NoteKind.OLD_SETTINGS_UNREADABLE.stored))
    }

    fun secrets(): Prepared {
        val preferences = legacy.preferences()
        val disk = oldWebdav(preferences).firstOrNull()
        val found = legacySecrets(preferences, disk?.takeIf(into::holds))
        val unstored = found.unstorable.toMutableSet()
        val stored = mutableSetOf<String>()
        var failure: Exception? = null
        for (secret in found.storable) {
            try {
                if (secrets.save(secret.id, secret.oldAddress, secret.value)) {
                    stored += secret.id
                } else {
                    unstored += secret.id
                }
            } catch (error: Exception) {
                unstored += secret.id
                failure = error
            }
        }
        if (stored.any { it.startsWith(AI_TOKEN_PREFIX) }) notes.note(Note(NoteKind.AI_KEY_CARRIED))
        notes.unlist(stored.map { Note(NoteKind.SECRET, it).stored }.toSet())
        notes.list(unstored.map { Note(NoteKind.SECRET, it) })
        val unkept = unkeptServices(preferences, found.storable.map { it.value }.toSet() + found.refused)
        if (unkept.isNotEmpty()) notes.list(listOf(Note(NoteKind.SERVICE_KEY, unkept.joinToString("、"))))
        failure?.let { throw it }
        return nothingToApply(Category.SECRETS)
    }

    private fun heldBySwitchedOff(deleted: Collection<PinyinWord>): Set<PinyinWord> =
        heldBySwitchedOff(deleted, { switchedOffDictionaries(legacy.collections) }, readDictionary)

    fun dictionaries(): Prepared {
        val steps = switchedOffDictionaries(legacy.collections).mapNotNull { dictionary ->
            scratch.create()
            val file = File(scratch.directory, "dictionary-${dictionary.id}.$SEED_EXTENSION")
            val entries = runCatching { writeSeedText(dictionary, readDictionary, file) }.getOrNull()
            if (entries == null) {
                notes.list(listOf(Note(NoteKind.BROKEN_COLLECTION, dictionary.name)))
                return@mapNotNull null
            }
            if (entries == 0) return@mapNotNull null
            Step(file, entries) { it.keepSwitchedOff(file, dictionary.name, legacySourceMark(dictionary.id)) }
        }
        if (steps.isEmpty()) return nothingToApply(Category.DICTIONARIES)
        return Prepared(Category.DICTIONARIES, steps)
    }

    fun words(): Prepared {
        if (!legacy.journal.isFile) return nothingToApply(Category.WORDS)
        val preferences = runCatching { legacy.preferences() }.getOrNull()
        val wubi = preferences?.let(::wubiDictionary)
        val manual = runCatching { manualWords(legacy, scratch.directory) }.getOrDefault(emptySet())
        val shuangpin = preferences?.let { runCatching { oldShuangpinReadings(it) }.getOrNull() }
        val (journalled, positions) = readingCopy(legacy.journal, scratch.directory) {
            it.operations() to it.positions()
        }
        val deleted = journalled.filter { it.deleted && it.dictionary == "pinyin" }
        val held = heldBySwitchedOff(deleted.map { PinyinWord(it.key, it.value) })
        val operations = journalled.filterNot {
            it.deleted && it.dictionary == "pinyin" && PinyinWord(it.key, it.value) in held
        }
        val ordered = legacy.lexicon()?.let { lexicon ->
            runCatching {
                readingCopy(lexicon, scratch.directory) {
                    planWords(operations, positions, DatabaseLexicon(it), wubi, shuangpin, manual)
                }
            }.getOrNull()
        }
        val plan = ordered ?: planWords(operations, positions, NoLexicon, wubi, shuangpin, manual)
        if (progress.copying()) {
            checkNotNull(preferences)
            if (plan.unconverted > 0) notes.list(listOf(Note(NoteKind.POSITIONS_UNCONVERTED, plan.unconverted)))
            return scratch.merging(Category.WORDS, "words", plan.copies)
        }
        progress.oweCopies(preferences == null && plan.respellable > 0)
        val lists = scratch.wordLists("words", plan.ranked)
        val merges = scratch.snapshots("words", plan.records)
        if (plan.skipped > 0) notes.list(listOf(Note(NoteKind.WORDS_SKIPPED, plan.skipped)))
        if (plan.beyondKept > 0) notes.list(listOf(Note(NoteKind.RANKED_FAR, plan.beyondKept)))
        if (plan.unconverted > 0) notes.list(listOf(Note(NoteKind.POSITIONS_UNCONVERTED, plan.unconverted)))
        val count = Step { target ->
            val missing = lists.sumOf(target::unplaced)
            if (missing > 0) notes.list(listOf(Note(NoteKind.WORDS_UNRANKED, missing)))
            notes.noteBuiltIn(merges.sumOf(target::builtInNow))
            true
        }
        val steps = lists.map { file -> Step(file, scratch.lines(file)) { it.importWords(file) } } +
            merges.map(scratch::mergeStep) + listOfNotNull(count.takeIf { lists.isNotEmpty() || merges.isNotEmpty() })
        return if (steps.isEmpty()) {
            nothingToApply(Category.WORDS)
        } else {
            Prepared(Category.WORDS, steps) { it.persist() }
        }
    }

    fun shortcutPhrases(): Prepared {
        val operations = if (legacy.journal.isFile) {
            readingCopy(legacy.journal, scratch.directory) { it.operations() }
        } else {
            emptyList()
        }
        val tables = runCatching(::phraseTables).getOrElse {
            notes.list(listOf(Note(NoteKind.BROKEN_PHRASE_TABLE, "?")))
            LegacyPhraseTables(emptyList(), 0)
        }
        notes.list(listOfNotNull(Note(NoteKind.BROKEN_PHRASE_TABLE, tables.broken).takeIf { tables.broken > 0 }))
        state.edit().putBoolean(TABLES_LEFT_TO_PACKS, true).commit()
        if (!legacy.readable()) state.edit().putBoolean(TABLES_UNSORTED, true).commit()
        val records = planShortcutPhrases(operations)
        notes.noteCount(NoteKind.PHRASES_CODED, broughtCount(records) + tablePhraseCount(tables.enabled, operations))
        return scratch.merging(Category.PHRASES, "phrases", records)
    }

    private fun phraseTables(): LegacyPhraseTables {
        if (!legacy.phraseTables.isDirectory) return LegacyPhraseTables(emptyList(), 0)
        val preferences = runCatching { legacy.preferences() }.getOrDefault(JSONObject())
        return readPhraseTables(legacy.phraseTables, preferences)
    }

    fun commonPhrases(): Prepared {
        val file = legacy.commonPhrases
        val seeded = legacy.commonSeeded.takeIf { it.isFile }?.readLines()?.toSet()
        val records = if (file.isFile) planCommonPhrases(file.readText(), factoryPhrases, seeded) else emptyList()
        notes.noteCount(NoteKind.PHRASES_COMMON, broughtCount(records))
        if (records.isNotEmpty() && keptPhrasesApart() && codedPhrases() == 0) into.keepPhrasesOutOfCandidates()
        return scratch.merging(Category.COMMON_PHRASES, "common", records)
    }

    private fun keptPhrasesApart(): Boolean =
        runCatching { legacy.preferences().optJSONObject("mixed_input")?.optBoolean("quick_phrase") != true }
            .getOrDefault(true)

    private fun codedPhrases(): Int? = runCatching {
        val operations = if (legacy.journal.isFile) {
            readingCopy(legacy.journal, scratch.directory) { it.operations() }
        } else {
            emptyList()
        }
        broughtCount(planShortcutPhrases(operations)) + tablePhraseCount(phraseTables().enabled, operations)
    }.getOrNull()

    fun pendingWords(): Prepared {
        val (requests, operations) = listOf(legacy.pendingWords, legacy.pendingCollections).map { file ->
            file.takeIf { it.isFile }?.readText()
        }
        if (requests == null && operations == null) return nothingToApply(Category.PENDING)
        val latest = runCatching {
            readingCopy(legacy.journal, scratch.directory) { journal ->
                journal.operations().maxOfOrNull { it.updatedAt }
            }
        }.getOrNull() ?: 0L
        val records = planPending(requests, operations, latest + 1, ::heldBySwitchedOff)
        return scratch.merging(Category.PENDING, "pending", records)
    }

    fun helpcodes(): Prepared {
        val library = helpcodeTables(files)
        copyHelpcodes(legacy.helpcodes, library)
        val broken = copyHelpcodePacks(legacy.helpcodePacks, library)
        if (broken > 0) notes.list(listOf(Note(NoteKind.BROKEN_HELPCODE_PACK, broken)))
        return nothingToApply(Category.HELPCODES)
    }

    fun packs(): Prepared {
        val unsorted = state.getBoolean(TABLES_UNSORTED, false) || !legacy.readable()
        val merged = progress.done(Category.PHRASES) && !state.contains(TABLES_LEFT_TO_PACKS)
        val arrival = bringPacks(legacy, files, unsorted, merged)
        notes.unlist(notes.listed().filter { NoteKind.of(it) in SUPERSEDED_BY_PACKS }.toSet())
        notes.list(listOfNotNull(tablesNote(arrival, unsorted, merged)))
        listPacksKeptOut()
        return nothingToApply(Category.PACKS)
    }

    fun listPacksKeptOut() {
        val count = packsNotHeldHere(legacy, files)
        notes.unlist(notes.listed().filter { NoteKind.of(it) == NoteKind.PACKS_KEPT_OUT }.toSet())
        if (count > 0) notes.list(listOf(Note(NoteKind.PACKS_KEPT_OUT, count)))
    }

    private fun tablesNote(arrival: PacksArrival, unsorted: Boolean, merged: Boolean): Note? = when {
        unsorted && arrival.switchable > 0 -> Note(NoteKind.PACKS_OFF, arrival.switchable)

        !unsorted && merged && arrival.tablesWereOn > 0 ->
            Note(NoteKind.PHRASE_TABLES_MERGED, arrival.tablesWereOn)

        else -> null
    }

    fun clipboard(): Prepared {
        val file = legacy.clipboard
        if (!file.isFile) return nothingToApply(Category.CLIPBOARD)
        val older = clipboardEntries(file.readText())
        val wanted = runCatching {
            legacy.preferences().opt("clipboard_history") == true &&
                legacy.androidSettings().opt("platform.android.incognito") != true
        }.getOrNull()
        if (wanted != true) {
            val reason = if (wanted == null) NoteKind.CLIPBOARD_WITHHELD else NoteKind.CLIPBOARD_OFF
            if (older.isNotEmpty()) notes.list(listOf(Note(reason, older.size)))
            return nothingToApply(Category.CLIPBOARD)
        }
        val step = Step(records = older.size) {
            into.adoptClipboard(older)
            true
        }
        return Prepared(Category.CLIPBOARD, listOf(step)) { history().persist() }
    }

    fun translations(): Prepared {
        val source = legacy.translations
        val destination = File(files, "custom_translations.txt")
        if (source.isFile && !destination.exists()) {
            copyWhole(source, destination)
            notes.noteCount(NoteKind.TRANSLATION_ENTRIES, CustomTranslations(destination).summary().entries)
        }
        return nothingToApply(Category.TRANSLATIONS)
    }

    fun statistics(): Prepared {
        val file = legacy.statistics
        if (!file.isFile) return nothingToApply(Category.STATISTICS)
        val old = planStatistics(file.readText())
        check(into.write(old.settings, emptyMap()))
        check(statisticsStore().mergeImported(old.snapshot))
        return nothingToApply(Category.STATISTICS)
    }

    fun skinLibrary(): Prepared {
        val brought = bringLibrary(legacy.skinLibrary, appSkins(files), skinNames)
        notes.unlist(notes.listed().filter { NoteKind.of(it) == NoteKind.RENAMED_SKINS }.toSet())
        notes.list(brought.notes)
        listSkippedSkins(brought.skipped)
        state.edit().putString(RENAMED_SKINS, JSONObject(brought.renamed).toString())
            .putInt(SKINS_REFUSED_BY_LIBRARY, brought.skipped).commit()
        progress.finish(Category.SKINS)
        return nothingToApply(Category.SKINS)
    }

    fun skinChoices(): Prepared {
        check(progress.done(Category.SKINS))
        val library = appSkins(files)
        val table = state.getString(RENAMED_SKINS, null) ?: "{}"
        val stored = JSONObject(boundedJson(table, MAX_OWN_FILE_JSON_ELEMENTS))
        val renamed = stored.keys().asSequence().associateWith(stored::getString)
        val brought = bringChoices(legacy.preferences(), library, skinNames, renamed)
        check(SkinChoice(settings, library::design).adopt(brought.looks))
        notes.unlist(notes.listed().filter { NoteKind.of(it) == NoteKind.RENAMED_THEME }.toSet())
        listSkippedSkins(state.getInt(SKINS_REFUSED_BY_LIBRARY, 0) + brought.skipped)
        progress.finish(Category.SKIN_CHOICES)
        return nothingToApply(Category.SKIN_CHOICES)
    }

    private fun listSkippedSkins(count: Int) {
        if (count == 0) return
        notes.unlist(notes.listed().filter { NoteKind.of(it) == NoteKind.SKINS_SKIPPED }.toSet())
        notes.list(listOf(Note(NoteKind.SKINS_SKIPPED, count)))
    }
}
