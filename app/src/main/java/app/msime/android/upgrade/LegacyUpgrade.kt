package app.msime.android.upgrade

import android.content.SharedPreferences
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.AppModeRepository
import app.msime.android.data.CustomTranslations
import app.msime.android.data.custom.helpcodeTables
import app.msime.android.data.legacySourceMark
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.RecentItems
import app.msime.android.settings.ReleasedEdition
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.boundedJson
import app.msime.android.settings.markEditionImported
import app.msime.android.settings.turnsOnSending
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinLibrary
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class Category {
    SETTINGS,
    SECRETS,
    WORDS,
    PHRASES,
    COMMON_PHRASES,
    PENDING,
    HELPCODES,
    CLIPBOARD,
    TRANSLATIONS,
    RECENTS,
    APP_MODES,
    SKINS,
    SKIN_CHOICES,
    STATISTICS,
    PACKS,
    DICTIONARIES
}

interface UserDataTarget : AutoCloseable {
    fun stage(file: File) {}

    fun importWords(words: File): Boolean

    fun merge(snapshot: File): Boolean

    fun unplaced(words: File): Int = 0

    fun builtInNow(snapshot: File): Int = 0

    fun inCodeTable(dictionary: String, code: String, word: String): Boolean = false

    fun persist(): Boolean = true

    fun keepSwitchedOff(words: File, name: String, source: String): Boolean = false

    override fun close() {}
}

internal class Step(val file: File? = null, val records: Int = 0, val run: (UserDataTarget) -> Boolean)

class Prepared internal constructor(
    internal val category: Category,
    internal val steps: List<Step>,
    internal val confirm: (UserDataTarget) -> Boolean = { true }
)

sealed interface Opening {
    class Ready(val import: LegacyUpgrade.FileImport, val target: UserDataTarget) : Opening

    class Unavailable(val reason: String) : Opening
}

private val ONE_AT_A_TIME = Any()
private const val LINES_AT_ONCE = 200
private const val RECORDS_AT_ONCE = 200
private const val KEY_STORE_TRIES = 3
private const val NO_LEGACY_DATA = "no_legacy_data"
private const val UNSUPPORTED = "unsupported"
private const val COPIES_OWED = "shuangpin_copies_owed"
private const val COPYING = "copying_shuangpin_copies"
private const val TABLES_LEFT_TO_PACKS = "phrase_tables_left_to_packs"
private const val TABLES_UNSORTED = "phrase_tables_unsorted"
private val SUPERSEDED_BY_PACKS = setOf(NoteKind.DISABLED_PHRASES, NoteKind.PHRASE_POSITIONS)
private const val RENAMED_SKINS = "renamed_skins"
private const val SKINS_REFUSED_BY_LIBRARY = "skins_refused_by_library"
private const val NOTICES = "notices"
private const val PHRASES_CLOSED = "phrases_closed"

class BroughtPhrases(val coded: Int, val common: Int, val mixedIn: Boolean)
private val NETWORK_KEYS = setOf(
    SettingKeys.SyncWebdavUrl.STORAGE,
    SettingKeys.SyncWebdavUsername.STORAGE,
    SettingKeys.SyncBackend.STORAGE
)
private const val REFUSED = "Refused"
private const val NOT_STORED = "NotStored"
internal const val CRASHED = "Crashed"
private const val PREPARE = "prepare"
internal const val WAITING_SETTINGS = "waiting_settings"
private val BEHIND_VOICE_INPUT =
    setOf(SettingKeys.VoiceInputAsrProvider.STORAGE, SettingKeys.VoiceInputPolishText.STORAGE)
private const val GLOBAL_MODE = "global"
private const val LANGUAGE_CHOICE_ADOPTED = "language_choice_adopted"
private const val IN_FLIGHT = "upgrade-in-flight"
private const val CLOSED_BY_FAILURE = "closed_by_failure"
internal const val HELPCODE_COPIES_SETTLED = "helpcode_copies_settled"
private val AT_START = setOf(Category.SETTINGS, Category.RECENTS, Category.APP_MODES)

internal fun keepsFailedKinds(state: SharedPreferences): Boolean = Category.values().any {
    state.contains("failed_${it.name}") && !state.getBoolean("forsaken_${it.name}", false)
}

internal fun gaveUp(state: SharedPreferences, category: Category): Boolean =
    state.getBoolean("forsaken_${category.name}", false)

internal fun releasedDataSettled(state: SharedPreferences): Boolean =
    state.getBoolean(NO_LEGACY_DATA, false) || Category.values().all {
        state.getBoolean("done_${it.name}", false) || state.contains("failed_${it.name}")
    }

private fun recordedLeftBehind(state: SharedPreferences): Set<String> = state.getStringSet(UNSUPPORTED, null).orEmpty()

internal fun recordedContentLeftBehind(state: SharedPreferences, legacy: LegacyData): List<String> {
    val unread = state.contains("failed_${Category.PHRASES.name}") &&
        !state.getBoolean("forsaken_${Category.PHRASES.name}", false) && legacy.phraseTables.isDirectory
    val skins = listOf(Category.SKINS, Category.SKIN_CHOICES)
        .any { state.contains("failed_${it.name}") && !state.getBoolean("forsaken_${it.name}", false) }
    val unknownNotices = state.getStringSet(NOTICES, null).orEmpty().filter { NoteKind.of(it) == null }
    return recordedLeftBehind(state).toList() + unknownNotices +
        listOfNotNull(
            Note(NoteKind.DISABLED_PHRASES, "?").stored.takeIf { unread },
            Note(NoteKind.SKINS_UNFINISHED, "?").stored.takeIf { skins }
        )
}

class LegacyUpgrade internal constructor(
    private val files: File,
    private val cache: File,
    private val settings: SharedPreferences,
    private val state: SharedPreferences,
    private val secrets: SecretSaver,
    private val history: () -> ClipboardHistory,
    private val statisticsStore: () -> StatisticsStore,
    private val released: (String) -> Map<String, *>,
    private val build: Long,
    private val layoutName: String,
    private val skinNames: SkinNames,
    private val factoryPhrases: Set<String>,
    private val sending: SendingRules,
    private val readDictionary: DictionaryReader = ::readEntries
) {
    private val legacy = LegacyData(files)
    private val scratch = File(cache, "upgrade/" + UUID.randomUUID())
    private val attempts = MigrationAttempts(state, File(files, IN_FLIGHT))

    fun hasReleasedData(): Boolean = legacy.present()

    fun pending(): Boolean = !state.getBoolean(NO_LEGACY_DATA, false) &&
        (Category.values().any { !done(it) && !forsook(it) } || copiesDue())

    private fun copiesDue(): Boolean = state.getBoolean(COPIES_OWED, false) && legacy.present() && settingsReadable()

    private fun settingsReadable(): Boolean = runCatching { legacy.preferences() }.isSuccess

    fun settled(): Boolean = releasedDataSettled(state)

    fun retry() {
        val failed = unforsaken()
        val skipped = attempts.skippedKinds().map(Category::valueOf)
        val editor = state.edit()
        for (category in failed) editor.remove(failed(category))
        for (category in failed.filter(::paused)) editor.remove(failureCount(category))
        for (category in skipped) editor.remove("done_${category.name}")
        if (Category.WORDS in skipped) editor.remove(COPYING)
        editor.commit()
        for (category in failed + skipped) attempts.forget(category.name)
    }

    fun skipped(): Int = attempts.skippedRecords()

    fun unforsaken(): List<Category> = failures().keys.filterNot(::forsook).sorted()

    private fun forsook(category: Category): Boolean = state.getBoolean(forsaken(category), false)

    fun held(category: Category): Int? = if (category == Category.PACKS) {
        runCatching { packsOnlyThere(legacy, files).count { isPackKind(it.parentFile!!) } }.getOrNull()
    } else {
        heldIn(category, legacy, scratch)
    }

    fun forsake(category: Category) {
        state.edit().putBoolean(forsaken(category), true).commit()
    }

    internal fun forgiveAfterUpdate() {
        if (!attempts.newBuild(build) || !legacy.present()) return
        val editor = state.edit()
        for (kind in attempts.skippedKinds()) editor.remove("done_$kind")
        if (Category.WORDS.name in attempts.skippedKinds()) editor.remove(COPYING)
        for (category in Category.values().filter { paused(it) && !forsook(it) }) {
            editor.remove(failed(category)).remove(failureCount(category))
        }
        editor.commit()
        attempts.forgiveAll(build)
    }

    fun timesFailed(category: Category): Int = state.getInt(failureCount(category), 0)

    internal fun reopenFailed() {
        val editor = state.edit()
        for (category in Category.values().filterNot { it in AT_START || done(it) || paused(it) || forsook(it) }) {
            editor.remove(failed(category))
        }
        editor.commit()
    }

    internal fun abandon(error: Throwable) {
        val reason = error.javaClass.simpleName
        for (category in Category.values().filterNot { done(it) || it in failures() }) {
            if (category == Category.SECRETS) {
                state.edit().putString(failed(category), reason).commit()
            } else {
                fail(category, reason)
            }
        }
        attempts.leave()
    }

    fun failures(): Map<Category, String> =
        Category.values().mapNotNull { category -> state.getString(failed(category), null)?.let { category to it } }
            .toMap()

    fun unsupported(): Set<String> {
        val skipped = attempts.skippedRecords()
        return if (skipped > 0) listed() + Note(NoteKind.BATCH_SKIPPED, skipped).stored else listed()
    }

    private fun listed(): Set<String> = recordedLeftBehind(state)

    fun notices(): Set<String> = state.getStringSet(NOTICES, null).orEmpty()

    fun importSettings() {
        if (!legacy.present() && done(Category.SETTINGS)) {
            listOf(Category.SKINS, Category.SKIN_CHOICES).filterNot(::done).forEach(::finish)
        }
        if (state.getBoolean(NO_LEGACY_DATA, false) || done(Category.SETTINGS)) return
        if (!legacy.present()) {
            state.edit().putBoolean(NO_LEGACY_DATA, true).commit()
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
                if (customLayoutNeedsEditing(files)) note(Note(NoteKind.LAYOUT_NEEDS_EDITING))
            }
            val disk = oldWebdav(preferences).firstOrNull()
            val taken = disk != null && !settings.contains(SettingKeys.SyncWebdavUrl.STORAGE)
            val values = if (taken) old.values else old.values - NETWORK_KEYS
            val chosenSince = reopen()
            val privacy = if (device == null) {
                CLOSED_PRIVACY.filterKeys { !settings.contains(it) }
            } else {
                old.privacy - chosenSince
            }
            writeSettings(values, privacy)
            if (taken) note(Note(NoteKind.WEBDAV_REMOTE))
            val unused = oldWebdav(preferences).size - if (holds(disk)) 1 else 0
            if (unused > 0) list(listOf(Note(NoteKind.WEBDAV_UNUSED, unused)))
            state.edit().putStringSet(UNSUPPORTED, listed() + old.unsupported.map { it.stored }).commit()
            finish(Category.SETTINGS)
        } catch (error: Throwable) {
            if (!state.contains(CLOSED_BY_FAILURE)) close()
            fail(Category.SETTINGS, error.javaClass.simpleName)
        }
    }

    private fun readOr(broken: Note, read: () -> JSONObject): JSONObject? = try {
        read()
    } catch (error: JSONException) {
        list(listOf(broken))
        null
    }

    private fun writeSettings(values: Map<String, Any>, privacy: Map<String, Boolean>) {
        val turningOn = SettingCatalog.entries.filter { entry ->
            val incoming = values[entry.storage]
            incoming != null && !settings.contains(entry.storage) && entry.turnsOnSending(entry.offline, incoming)
        }
        rewrite(values - turningOn.map { it.storage }.toSet(), privacy)
        val (services, switches) = turningOn.map { it.storage }.partition { it in BEHIND_VOICE_INPUT }
        val voiceOff = settings.all[SettingKeys.VoiceInputVoiceInput.STORAGE] != true
        val quiet = if (voiceOff) services else emptyList()
        rewrite(values.filterKeys { it in quiet }, emptyMap())
        val (harmless, loud) = switches.partition(::sendsNothingHere)
        rewrite(values.filterKeys { it in harmless }, emptyMap())
        list((services - quiet.toSet() + loud).map { keptOff(it, values) })
    }

    private fun keptOff(key: String, values: Map<String, Any>): Note {
        val recognizer = values[SettingKeys.VoiceInputAsrProvider.STORAGE]?.toString()
        val cloud = recognizer?.takeIf { it != AsrProvider.LOCAL.id }
        return if (key == SettingKeys.VoiceInputVoiceInput.STORAGE && cloud != null) {
            Note(NoteKind.KEPT_OFF, "$key@$cloud")
        } else {
            Note(NoteKind.KEPT_OFF, key)
        }
    }

    private fun rewrite(values: Map<String, Any>, privacy: Map<String, Boolean>) {
        var written = false
        sending.settings.rewrite { written = write(values, privacy) }
        check(written)
    }

    private fun sendsNothingHere(key: String): Boolean = when (key) {
        SettingKeys.VoiceInputVoiceInput.STORAGE ->
            !settings.getString(SettingKeys.VoiceInputAsrProvider.STORAGE, null).isNullOrEmpty() &&
                settings.contains(SettingKeys.VoiceInputPolishText.STORAGE) && sending.voiceSendsNothing()

        SettingKeys.SyncBackend.STORAGE -> settings.all[SettingKeys.SyncEnabled.STORAGE] != true

        SettingKeys.GeneralCandidateTranslations.STORAGE -> noService(SettingKeys.TranslationProvider.STORAGE)

        SettingKeys.GeneralEnglishCandidateTranslations.STORAGE ->
            noService(SettingKeys.TranslationEnglishProvider.STORAGE)

        else -> false
    }

    private fun noService(provider: String): Boolean = settings.all[provider].let { it == null || it == "none" }

    private fun noteBuiltIn(words: Int) {
        if (words <= 0) return
        replaceNotice(NoteKind.BUILTIN_WORDS, words)
    }

    private fun holds(disk: Webdav?): Boolean =
        disk != null && settings.getString(SettingKeys.SyncWebdavUrl.STORAGE, null) == disk.url

    private fun note(notice: Note) {
        state.edit().putStringSet(NOTICES, notices() + notice.stored).commit()
    }

    private fun close() {
        val untouched = CLOSED_PRIVACY.keys.filterNot(settings::contains).toSet()
        state.edit().putStringSet(CLOSED_BY_FAILURE, untouched).commit()
        write(emptyMap(), CLOSED_PRIVACY.filterKeys { it in untouched })
    }

    private fun reopen(): Set<String> {
        val closed = state.getStringSet(CLOSED_BY_FAILURE, null).orEmpty()
        if (closed.isEmpty()) return emptySet()
        val changed = closed.filter { settings.all[it] != CLOSED_PRIVACY[it] }.toSet()
        val editor = settings.edit()
        for (key in closed - changed) editor.remove(key)
        editor.commit()
        state.edit().remove(CLOSED_BY_FAILURE).commit()
        return changed
    }

    fun importUsage(released: (String) -> Map<String, *>, recents: RecentItems, modes: AppModeRepository) {
        if (!legacy.present()) return
        once(Category.RECENTS) {
            for ((kind, name) in listOf("emoji" to "android-emoji-recents", "symbol" to "android-symbol-recents")) {
                (released(name)["items"] as? String)?.let { recents.adopt(kind, recentItems(it)) }
            }
            check(recents.persist())
        }
        once(Category.APP_MODES) {
            val stored = released("android-input-modes")
            check(modes.adopt(appModes(stored)))
            val everywhere = stored[GLOBAL_MODE] as? Boolean
            if (everywhere != null && legacy.preferences().text("ime_mode_scope", "app") == GLOBAL_MODE) {
                val values = mapOf(SettingsStore.K_ENGLISH_MODE to everywhere, LANGUAGE_CHOICE_ADOPTED to true)
                check(write(values, emptyMap()))
            }
        }
    }

    fun settleHelpcodeCopies() {
        val waiting = listOf(Category.SETTINGS, Category.HELPCODES, Category.PACKS).any { !done(it) }
        if (waiting || state.getBoolean(HELPCODE_COPIES_SETTLED, false)) return
        val chosenThere = if (legacy.present()) chosenHelpcodePacks(legacy) ?: return else emptySet()
        val inUse = chosenThere.map { CustomSchemeChoice.PREFIX + it } + listOfNotNull(
            settings.getString(SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE, null),
            settings.getString(SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE, null)
        )
        runCatching { dropSpareHelpcodeCopies(files, legacy.helpcodes, inUse.toSet()) }
            .onSuccess { state.edit().putBoolean(HELPCODE_COPIES_SETTLED, true).commit() }
    }

    fun prepare(): List<Prepared> = synchronized(ONE_AT_A_TIME) { collect() }

    private fun collect(): List<Prepared> {
        forgiveAfterUpdate()
        openOrShelveCopies()
        if (!pending() || !legacy.present()) return emptyList()
        attempts.resume()
        scratch.deleteRecursively()
        runCatching(::listLeftBehind)
        return listOfNotNull(
            attempt(Category.SECRETS) { secrets() },
            attempt(Category.WORDS) { words() },
            attempt(Category.PHRASES) { shortcutPhrases() },
            attempt(Category.COMMON_PHRASES) { commonPhrases() },
            attempt(Category.PENDING) { pendingWords() },
            attempt(Category.HELPCODES) { helpcodes() },
            attempt(Category.CLIPBOARD) { clipboard() },
            attempt(Category.TRANSLATIONS) { translations() },
            attempt(Category.SKINS) { skinLibrary() },
            attempt(Category.SKIN_CHOICES) { skinChoices() },
            attempt(Category.STATISTICS) { statistics() },
            attempt(Category.PACKS) { packs() },
            attempt(Category.DICTIONARIES) { dictionaries() }
        )
    }

    private fun openOrShelveCopies() {
        val words = "done_${Category.WORDS.name}"
        if (done(Category.WORDS) && copiesDue()) {
            state.edit().putBoolean(COPYING, true).remove(words).commit()
        } else if (state.getBoolean(COPYING, false) && legacy.present() && !settingsReadable()) {
            state.edit().putBoolean(words, true).remove(failed(Category.WORDS)).remove(COPYING).commit()
        }
    }

    fun stage(prepared: List<Prepared>, target: UserDataTarget) {
        for (item in prepared.filterNot { done(it.category) }) {
            item.steps.forEachIndexed { index, step ->
                val piece = piece(item.category, index)
                if (step.file != null && !attempts.deadly(piece)) {
                    attempts.enter(piece)
                    runCatching { target.stage(step.file) }
                }
            }
        }
        attempts.leave()
    }

    private fun piece(category: Category, index: Any): String = "${category.name}:$index"

    fun application(prepared: List<Prepared>, target: UserDataTarget): Application = Application(prepared, target)

    inner class Application internal constructor(prepared: List<Prepared>, private val target: UserDataTarget) {
        private val remaining = ArrayDeque(prepared.filterNot { done(it.category) })
        private val applied = ArrayList<Prepared>()
        private var next = 0

        fun announce() {
            while (true) {
                val item = remaining.firstOrNull() ?: break
                val piece = piece(item.category, next)
                if (!attempts.deadly(piece)) return attempts.enter(piece)
                val records = item.steps[next].records
                if (records > 0) attempts.skip(piece, records)
                advance(item)
            }
            attempts.leave()
        }

        fun step(): Boolean {
            val item = remaining.firstOrNull() ?: return false
            try {
                if (item.steps[next].run(target)) {
                    advance(item)
                } else {
                    fail(item.category, REFUSED)
                    drop()
                }
            } catch (error: Throwable) {
                fail(item.category, error.javaClass.simpleName)
                drop()
            }
            return true
        }

        fun seal() {
            for (item in applied) {
                try {
                    if (item.confirm(target)) finish(item.category) else fail(item.category, NOT_STORED)
                } catch (error: Throwable) {
                    fail(item.category, error.javaClass.simpleName)
                }
            }
            applied.clear()
            if (remaining.isEmpty()) {
                attempts.leave()
                scratch.deleteRecursively()
            }
        }

        private fun advance(item: Prepared) {
            if (++next < item.steps.size) return
            applied.add(item)
            drop()
        }

        private fun drop() {
            remaining.removeFirst()
            next = 0
        }
    }

    fun apply(prepared: List<Prepared>, target: UserDataTarget) {
        val application = application(prepared, target)
        do {
            application.announce()
            val more = application.step()
            application.seal()
        } while (more)
    }

    fun importExport(bytes: ByteArray, target: UserDataTarget): ImportResult {
        val import = fileImport(bytes)
        import.stage(target)
        while (import.step()) Unit
        import.seal(target)
        return import.result
    }

    fun openImport(bytes: ByteArray, open: () -> UserDataTarget): Opening = try {
        val target = open()
        val import = fileImport(bytes)
        import.stage(target)
        Opening.Ready(import, target)
    } catch (error: Throwable) {
        Opening.Unavailable(error.javaClass.simpleName)
    }

    fun fileImport(bytes: ByteArray): FileImport = FileImport(bytes)

    inner class FileImport internal constructor(private val bytes: ByteArray) {
        private val steps = ArrayDeque<() -> Unit>()
        private var stored = true
        private var edition: ReleasedEdition? = null
        private var awaitingSeal = false

        var result = ImportResult.FAILED
            private set

        fun stage(target: UserDataTarget) {
            try {
                val (export, verdict) = exportOrNull(bytes, target::inCodeTable)
                result = verdict
                if (export != null) plan(export, target)
            } catch (error: Throwable) {
                abandon()
            }
        }

        fun step(): Boolean {
            val next = steps.removeFirstOrNull() ?: return false
            try {
                next()
            } catch (error: Throwable) {
                abandon()
            }
            return steps.isNotEmpty()
        }

        fun seal(target: UserDataTarget) {
            if (!awaitingSeal) return
            awaitingSeal = false
            try {
                stored = stored && target.persist() && history().persist()
                if (stored) edition?.let(state::markEditionImported)
                result = if (stored) ImportResult.IMPORTED else ImportResult.FAILED
            } catch (error: Throwable) {
                result = ImportResult.FAILED
            }
            scratch.deleteRecursively()
        }

        private fun abandon() {
            steps.clear()
            result = ImportResult.FAILED
            scratch.deleteRecursively()
        }

        private fun plan(export: Export, target: UserDataTarget) {
            scratch.deleteRecursively()
            val lists = wordLists("export", export.ranked)
            val snapshots = snapshots("export", export.records)
            for (file in lists + snapshots) target.stage(file)
            val skins = backupSkins(export)
            steps.add {
                writeSettings(export.values, export.privacy)
                if (!done(Category.SETTINGS)) replace(export.replacement)
                skins?.let(::adopt)
                list(export.notes.toList())
                noteCount(NoteKind.PHRASES_CODED, export.codedPhrases)
                noteCount(NoteKind.PHRASES_COMMON, export.commonPhrases)
                if (export.codedPhrases > 0) reopenPhrasesToCandidates()
                if (export.phrasesKeptApart && export.codedPhrases == 0 && export.commonPhrases > 0) {
                    keepPhrasesOutOfCandidates()
                }
            }
            for (file in lists) steps.add { stored = stored && target.importWords(file) }
            for (file in snapshots) steps.add { stored = stored && target.merge(file) }
            if (export.clipboard.isNotEmpty()) steps.add { adopt(export.clipboard) }
            steps.add {
                noteBuiltIn(snapshots.sumOf(target::builtInNow))
                edition = export.edition
                result = ImportResult.FAILED
                awaitingSeal = true
            }
        }
    }

    fun bringClipboard() {
        val held = unsupported().filter { NoteKind.of(it) == NoteKind.CLIPBOARD_WITHHELD }
        if (held.isEmpty() || !legacy.clipboard.isFile) return
        adopt(clipboardEntries(legacy.clipboard.readText()))
        if (!history().persist()) return
        state.edit().putStringSet(UNSUPPORTED, listed() - held.toSet()).commit()
    }

    private fun wordLists(name: String, ranked: List<String>): List<File> = pieces(ranked).mapIndexed { index, lines ->
        output("$name$index.tsv", lines.joinToString("") { it + "\n" })
    }

    private fun snapshots(name: String, records: List<String>): List<File> =
        records.chunked(RECORDS_AT_ONCE).mapIndexed { index, piece ->
            output("$name$index.snapshot", snapshotText(piece))
        }

    private fun adopt(entries: List<ClipboardHistory.Entry>) {
        val history = history()
        history.setLimit(settings.getInt(SettingKeys.AndroidClipboardLimit.STORAGE, history.limit()))
        val refused = history.adopt(entries)
        if (refused > 0) list(listOf(Note(NoteKind.CLIPBOARD_SKIPPED, refused)))
    }

    private fun listLeftBehind() {
        unlist(listed().filter { NoteKind.of(it) == NoteKind.COLLECTIONS }.toSet())
        list(LeftBehind(legacy, files, scratch, released).items())
        if (settingsReadable()) unlist(setOf(NoteKind.OLD_SETTINGS_UNREADABLE.stored))
    }

    private fun secrets(): Prepared {
        val preferences = legacy.preferences()
        val disk = oldWebdav(preferences).firstOrNull()
        val found = legacySecrets(preferences, disk?.takeIf(::holds))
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
        if (stored.any { it.startsWith(AI_TOKEN_PREFIX) }) note(Note(NoteKind.AI_KEY_CARRIED))
        unlist(stored.map { Note(NoteKind.SECRET, it).stored }.toSet())
        list(unstored.map { Note(NoteKind.SECRET, it) })
        val unkept = unkeptServices(preferences, found.storable.map { it.value }.toSet() + found.refused)
        if (unkept.isNotEmpty()) list(listOf(Note(NoteKind.SERVICE_KEY, unkept.joinToString("、"))))
        failure?.let { throw it }
        return nothingToApply(Category.SECRETS)
    }

    private fun unlist(items: Set<String>) {
        if (listed().any(items::contains)) state.edit().putStringSet(UNSUPPORTED, listed() - items).commit()
    }

    private fun list(items: List<Note>) {
        if (items.isEmpty()) return
        state.edit().putStringSet(UNSUPPORTED, listed() + items.map { it.stored }).commit()
    }

    private fun heldBySwitchedOff(deleted: Collection<PinyinWord>): Set<PinyinWord> =
        heldBySwitchedOff(deleted, { switchedOffDictionaries(legacy.collections) }, readDictionary)

    private fun dictionaries(): Prepared {
        val steps = switchedOffDictionaries(legacy.collections).mapNotNull { dictionary ->
            scratch.mkdirs()
            val file = File(scratch, "dictionary-${dictionary.id}.$SEED_EXTENSION")
            val entries = runCatching { writeSeedText(dictionary, readDictionary, file) }.getOrNull()
            if (entries == null) {
                list(listOf(Note(NoteKind.BROKEN_COLLECTION, dictionary.name)))
                return@mapNotNull null
            }
            if (entries == 0) return@mapNotNull null
            Step(file, entries) { it.keepSwitchedOff(file, dictionary.name, legacySourceMark(dictionary.id)) }
        }
        if (steps.isEmpty()) return nothingToApply(Category.DICTIONARIES)
        return Prepared(Category.DICTIONARIES, steps)
    }

    private fun words(): Prepared {
        if (!legacy.journal.isFile) return nothingToApply(Category.WORDS)
        val preferences = runCatching { legacy.preferences() }.getOrNull()
        val wubi = preferences?.let(::wubiDictionary)
        val manual = runCatching { manualWords(legacy, scratch) }.getOrDefault(emptySet())
        val shuangpin = preferences?.let { runCatching { oldShuangpinReadings(it) }.getOrNull() }
        val (journalled, positions) = readingCopy(legacy.journal, scratch) { it.operations() to it.positions() }
        val deleted = journalled.filter { it.deleted && it.dictionary == "pinyin" }
        val held = heldBySwitchedOff(deleted.map { PinyinWord(it.key, it.value) })
        val operations = journalled.filterNot {
            it.deleted && it.dictionary == "pinyin" && PinyinWord(it.key, it.value) in held
        }
        val ordered = legacy.lexicon()?.let { lexicon ->
            runCatching {
                readingCopy(lexicon, scratch) {
                    planWords(operations, positions, DatabaseLexicon(it), wubi, shuangpin, manual)
                }
            }.getOrNull()
        }
        val plan = ordered ?: planWords(operations, positions, NoLexicon, wubi, shuangpin, manual)
        if (state.getBoolean(COPYING, false)) {
            checkNotNull(preferences)
            if (plan.unconverted > 0) list(listOf(Note(NoteKind.POSITIONS_UNCONVERTED, plan.unconverted)))
            return merging(Category.WORDS, "words", plan.copies)
        }
        oweCopies(preferences == null && plan.respellable > 0)
        val lists = wordLists("words", plan.ranked)
        val merges = snapshots("words", plan.records)
        if (plan.skipped > 0) list(listOf(Note(NoteKind.WORDS_SKIPPED, plan.skipped)))
        if (plan.beyondKept > 0) list(listOf(Note(NoteKind.RANKED_FAR, plan.beyondKept)))
        if (plan.unconverted > 0) list(listOf(Note(NoteKind.POSITIONS_UNCONVERTED, plan.unconverted)))
        val count = Step { target ->
            val missing = lists.sumOf(target::unplaced)
            if (missing > 0) list(listOf(Note(NoteKind.WORDS_UNRANKED, missing)))
            noteBuiltIn(merges.sumOf(target::builtInNow))
            true
        }
        val steps = lists.map { file -> Step(file, lines(file)) { it.importWords(file) } } +
            merges.map(::mergeStep) + listOfNotNull(count.takeIf { lists.isNotEmpty() || merges.isNotEmpty() })
        return if (steps.isEmpty()) {
            nothingToApply(Category.WORDS)
        } else {
            Prepared(Category.WORDS, steps) { it.persist() }
        }
    }

    private fun oweCopies(owed: Boolean) {
        if (state.getBoolean(COPIES_OWED, false) == owed) return
        state.edit().putBoolean(COPIES_OWED, owed).commit()
        val note = Note(NoteKind.SHUANGPIN_COPIES_OWED)
        if (owed) list(listOf(note)) else unlist(setOf(note.stored))
    }

    private fun pieces(ranked: List<String>): List<List<String>> {
        val pieces = ArrayList<ArrayList<String>>()
        for (lines in ranked.groupBy { it.substringBefore('\t') }.values) {
            if (pieces.isEmpty() || pieces.last().size + lines.size > LINES_AT_ONCE) pieces.add(ArrayList())
            pieces.last().addAll(lines)
        }
        return pieces
    }

    private fun shortcutPhrases(): Prepared {
        val operations = if (legacy.journal.isFile) {
            readingCopy(legacy.journal, scratch) { it.operations() }
        } else {
            emptyList()
        }
        val tables = runCatching(::phraseTables).getOrElse {
            list(listOf(Note(NoteKind.BROKEN_PHRASE_TABLE, "?")))
            LegacyPhraseTables(emptyList(), 0)
        }
        list(listOfNotNull(Note(NoteKind.BROKEN_PHRASE_TABLE, tables.broken).takeIf { tables.broken > 0 }))
        state.edit().putBoolean(TABLES_LEFT_TO_PACKS, true).commit()
        if (!settingsReadable()) state.edit().putBoolean(TABLES_UNSORTED, true).commit()
        val records = planShortcutPhrases(operations)
        noteCount(NoteKind.PHRASES_CODED, broughtCount(records) + tablePhraseCount(tables.enabled, operations))
        return merging(Category.PHRASES, "phrases", records)
    }

    private fun phraseTables(): LegacyPhraseTables {
        if (!legacy.phraseTables.isDirectory) return LegacyPhraseTables(emptyList(), 0)
        val preferences = runCatching { legacy.preferences() }.getOrDefault(JSONObject())
        return readPhraseTables(legacy.phraseTables, preferences)
    }

    private fun commonPhrases(): Prepared {
        val file = legacy.commonPhrases
        val seeded = legacy.commonSeeded.takeIf { it.isFile }?.readLines()?.toSet()
        val records = if (file.isFile) planCommonPhrases(file.readText(), factoryPhrases, seeded) else emptyList()
        noteCount(NoteKind.PHRASES_COMMON, broughtCount(records))
        if (records.isNotEmpty() && keptPhrasesApart() && codedPhrases() == 0) keepPhrasesOutOfCandidates()
        return merging(Category.COMMON_PHRASES, "common", records)
    }

    private fun keptPhrasesApart(): Boolean =
        runCatching { legacy.preferences().optJSONObject("mixed_input")?.optBoolean("quick_phrase") != true }
            .getOrDefault(true)

    private fun codedPhrases(): Int? = runCatching {
        val operations = if (legacy.journal.isFile) {
            readingCopy(legacy.journal, scratch) { it.operations() }
        } else {
            emptyList()
        }
        broughtCount(planShortcutPhrases(operations)) + tablePhraseCount(phraseTables().enabled, operations)
    }.getOrNull()

    private fun keepPhrasesOutOfCandidates() {
        val untouched = !settings.contains(SettingKeys.UtilityQuickPhraseCandidates.STORAGE)
        rewrite(mapOf(SettingKeys.UtilityQuickPhraseCandidates.STORAGE to false), emptyMap())
        if (untouched) state.edit().putBoolean(PHRASES_CLOSED, true).commit()
    }

    private fun reopenPhrasesToCandidates() {
        if (!state.contains(PHRASES_CLOSED)) return
        if (settings.all[SettingKeys.UtilityQuickPhraseCandidates.STORAGE] == false) {
            var written = false
            sending.settings.rewrite {
                written = settings.edit().putBoolean(SettingKeys.UtilityQuickPhraseCandidates.STORAGE, true).commit()
            }
            check(written)
        }
        state.edit().remove(PHRASES_CLOSED).commit()
    }

    private fun noteCount(kind: NoteKind, count: Int) {
        if (count > 0) replaceNotice(kind, count)
    }

    private fun replaceNotice(kind: NoteKind, count: Int) {
        val others = notices().filterNot { NoteKind.of(it) == kind }.toSet()
        state.edit().putStringSet(NOTICES, others + Note(kind, count).stored).commit()
    }

    private fun counted(kind: NoteKind): Int =
        notices().firstOrNull { NoteKind.of(it) == kind }?.substringAfter(':')?.toIntOrNull() ?: 0

    fun broughtTranslations(): Int = counted(NoteKind.TRANSLATION_ENTRIES)

    fun broughtPhrases(): BroughtPhrases? {
        val coded = counted(NoteKind.PHRASES_CODED)
        val common = counted(NoteKind.PHRASES_COMMON)
        if (coded + common == 0) return null
        val mixedIn = settings.all[SettingKeys.UtilityQuickPhraseCandidates.STORAGE] != false
        return BroughtPhrases(coded, common, mixedIn)
    }

    private fun pendingWords(): Prepared {
        val (requests, operations) = listOf(legacy.pendingWords, legacy.pendingCollections).map { file ->
            file.takeIf { it.isFile }?.readText()
        }
        if (requests == null && operations == null) return nothingToApply(Category.PENDING)
        val latest = runCatching {
            readingCopy(legacy.journal, scratch) { journal -> journal.operations().maxOfOrNull { it.updatedAt } }
        }.getOrNull() ?: 0L
        val records = planPending(requests, operations, latest + 1, ::heldBySwitchedOff)
        return merging(Category.PENDING, "pending", records)
    }

    private fun helpcodes(): Prepared {
        val library = helpcodeTables(files)
        copyHelpcodes(legacy.helpcodes, library)
        val broken = copyHelpcodePacks(legacy.helpcodePacks, library)
        if (broken > 0) list(listOf(Note(NoteKind.BROKEN_HELPCODE_PACK, broken)))
        return nothingToApply(Category.HELPCODES)
    }

    private fun packs(): Prepared {
        val unsorted = state.getBoolean(TABLES_UNSORTED, false) || !settingsReadable()
        val merged = done(Category.PHRASES) && !state.contains(TABLES_LEFT_TO_PACKS)
        val arrival = bringPacks(legacy, files, unsorted, merged)
        unlist(listed().filter { NoteKind.of(it) in SUPERSEDED_BY_PACKS }.toSet())
        list(listOfNotNull(tablesNote(arrival, unsorted, merged)))
        return nothingToApply(Category.PACKS)
    }

    private fun tablesNote(arrival: PacksArrival, unsorted: Boolean, merged: Boolean): Note? = when {
        unsorted && arrival.switchable > 0 -> Note(NoteKind.PACKS_OFF, arrival.switchable)

        !unsorted && merged && arrival.tablesWereOn > 0 ->
            Note(NoteKind.PHRASE_TABLES_MERGED, arrival.tablesWereOn)

        else -> null
    }

    private fun clipboard(): Prepared {
        val file = legacy.clipboard
        if (!file.isFile) return nothingToApply(Category.CLIPBOARD)
        val older = clipboardEntries(file.readText())
        val wanted = runCatching {
            legacy.preferences().opt("clipboard_history") == true &&
                legacy.androidSettings().opt("platform.android.incognito") != true
        }.getOrNull()
        if (wanted != true) {
            val reason = if (wanted == null) NoteKind.CLIPBOARD_WITHHELD else NoteKind.CLIPBOARD_OFF
            if (older.isNotEmpty()) list(listOf(Note(reason, older.size)))
            return nothingToApply(Category.CLIPBOARD)
        }
        val step = Step(records = older.size) {
            adopt(older)
            true
        }
        return Prepared(Category.CLIPBOARD, listOf(step)) { history().persist() }
    }

    private fun translations(): Prepared {
        val source = legacy.translations
        val destination = File(files, "custom_translations.txt")
        if (source.isFile && !destination.exists()) {
            copyWhole(source, destination)
            noteCount(NoteKind.TRANSLATION_ENTRIES, CustomTranslations(destination).summary().entries)
        }
        return nothingToApply(Category.TRANSLATIONS)
    }

    private fun statistics(): Prepared {
        val file = legacy.statistics
        if (!file.isFile) return nothingToApply(Category.STATISTICS)
        val old = planStatistics(file.readText())
        check(write(old.settings, emptyMap()))
        check(statisticsStore().mergeImported(old.snapshot))
        return nothingToApply(Category.STATISTICS)
    }

    private fun appSkins() = SkinLibrary(File(files, SkinLibrary.DIRECTORY))

    private fun skinLibrary(): Prepared {
        val brought = bringLibrary(legacy.skinLibrary, appSkins(), skinNames)
        unlist(listed().filter { NoteKind.of(it) == NoteKind.RENAMED_SKINS }.toSet())
        list(brought.notes)
        listSkippedSkins(brought.skipped)
        state.edit().putString(RENAMED_SKINS, JSONObject(brought.renamed).toString())
            .putInt(SKINS_REFUSED_BY_LIBRARY, brought.skipped).commit()
        finish(Category.SKINS)
        return nothingToApply(Category.SKINS)
    }

    private fun skinChoices(): Prepared {
        check(done(Category.SKINS))
        val library = appSkins()
        val table = state.getString(RENAMED_SKINS, null) ?: "{}"
        val stored = JSONObject(boundedJson(table, MAX_OWN_FILE_JSON_ELEMENTS))
        val renamed = stored.keys().asSequence().associateWith(stored::getString)
        val brought = bringChoices(legacy.preferences(), library, skinNames, renamed)
        check(SkinChoice(settings, library::design).adopt(brought.looks))
        unlist(listed().filter { NoteKind.of(it) == NoteKind.RENAMED_THEME }.toSet())
        listSkippedSkins(state.getInt(SKINS_REFUSED_BY_LIBRARY, 0) + brought.skipped)
        finish(Category.SKIN_CHOICES)
        return nothingToApply(Category.SKIN_CHOICES)
    }

    private fun listSkippedSkins(count: Int) {
        if (count == 0) return
        unlist(listed().filter { NoteKind.of(it) == NoteKind.SKINS_SKIPPED }.toSet())
        list(listOf(Note(NoteKind.SKINS_SKIPPED, count)))
    }

    private class BackupSkins(val looks: Map<Boolean, Look>, val brought: Int, val missed: String)

    private fun backupSkins(export: Export): BackupSkins? {
        val preferences = export.skinPreferences ?: return null
        val library = appSkins()
        val outcome = export.skins?.let { library.importAll(it, skinNames.copySuffix) }
        val choices = bringChoices(preferences, library, skinNames, outcome?.ids.orEmpty())
        val unread = export.skins != null && outcome == null
        val missed = if (unread) "?" else ((outcome?.failed ?: 0) + choices.skipped).toString()
        return BackupSkins(choices.looks, outcome?.let { it.added + it.skipped } ?: 0, missed)
    }

    private fun adopt(skins: BackupSkins) {
        check(SkinChoice(settings, appSkins()::design).adopt(skins.looks))
        if (skins.missed != "0") list(listOf(Note(NoteKind.BACKUP_SKINS, skins.missed)))
        if (skins.brought > 0) note(Note(NoteKind.BACKUP_SKINS_BROUGHT, skins.brought))
    }

    private fun nothingToApply(category: Category): Prepared = Prepared(category, listOf(Step { true }))

    private fun mergeStep(file: File): Step = Step(file, lines(file)) { it.merge(file) }

    private fun lines(file: File): Int = file.useLines { lines -> lines.count { it.isNotEmpty() } }

    private fun merging(category: Category, name: String, records: List<String>): Prepared {
        val files = snapshots(name, records)
        if (files.isEmpty()) return nothingToApply(category)
        return Prepared(category, files.map(::mergeStep)) { it.persist() }
    }

    private fun once(category: Category, bringOver: () -> Unit) {
        if (done(category)) return
        try {
            bringOver()
            finish(category)
        } catch (error: Throwable) {
            fail(category, error.javaClass.simpleName)
        }
    }

    private fun attempt(category: Category, prepare: () -> Prepared): Prepared? {
        if (done(category) || paused(category) || forsook(category)) return null
        if (category == Category.SECRETS && !done(Category.SETTINGS)) {
            if (Category.SETTINGS in failures()) {
                state.edit().putString(failed(category), WAITING_SETTINGS).commit()
            }
            return null
        }
        val piece = piece(category, PREPARE)
        if (attempts.deadly(piece)) {
            fail(category, CRASHED)
            return null
        }
        attempts.enter(piece)
        val prepared = try {
            prepare()
        } catch (error: Throwable) {
            fail(category, error.javaClass.simpleName)
            null
        }
        attempts.leave()
        return prepared
    }

    private fun output(name: String, content: String): File {
        scratch.mkdirs()
        return File(scratch, name).apply { writeText(content) }
    }

    private fun write(values: Map<String, Any>, privacy: Map<String, Boolean>): Boolean {
        val editor = settings.edit()
        for ((key, value) in values) {
            if (!settings.contains(key)) editor.put(key, value)
        }
        for ((key, allowed) in privacy) {
            if (!allowed || !settings.contains(key)) editor.putBoolean(key, allowed)
        }
        return editor.commit()
    }

    private fun replace(values: Map<String, Any>) {
        val editor = settings.edit()
        for ((key, value) in values) editor.put(key, value)
        editor.commit()
    }

    private fun SharedPreferences.Editor.put(key: String, value: Any) {
        when (value) {
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            else -> putString(key, value.toString())
        }
    }

    internal fun paused(category: Category): Boolean =
        category == Category.SECRETS && timesFailed(category) >= KEY_STORE_TRIES

    private fun done(category: Category): Boolean = state.getBoolean("done_${category.name}", false)

    private fun finish(category: Category) {
        val editor = state.edit().putBoolean("done_${category.name}", true).remove(failed(category))
            .remove(failureCount(category))
        if (category == Category.WORDS && state.getBoolean(COPYING, false)) {
            editor.remove(COPYING).remove(COPIES_OWED)
                .putStringSet(UNSUPPORTED, listed() - NoteKind.SHUANGPIN_COPIES_OWED.stored)
        }
        editor.commit()
    }

    private fun fail(category: Category, reason: String) {
        state.edit().putString(failed(category), reason).putInt(failureCount(category), timesFailed(category) + 1)
            .commit()
    }

    private fun failed(category: Category): String = "failed_${category.name}"

    private fun forsaken(category: Category): String = "forsaken_${category.name}"

    private fun failureCount(category: Category): String = "fails_${category.name}"
}
