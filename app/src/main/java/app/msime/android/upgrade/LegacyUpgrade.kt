package app.msime.android.upgrade

import android.content.SharedPreferences
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.AppModeRepository
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.settings.RecentItems
import java.io.File

sealed interface Opening {
    class Ready(val import: ReleasedFileImport, val target: UserDataTarget) : Opening

    class Unavailable(val reason: String) : Opening
}

private val ONE_AT_A_TIME = Any()
private const val IN_FLIGHT = "upgrade-in-flight"

class LegacyUpgrade internal constructor(
    private val files: File,
    cache: File,
    private val settings: SharedPreferences,
    private val state: SharedPreferences,
    secrets: SecretSaver,
    private val history: () -> ClipboardHistory,
    statisticsStore: () -> StatisticsStore,
    released: (String) -> Map<String, *>,
    build: Long,
    layoutName: String,
    private val skinNames: SkinNames,
    factoryPhrases: Set<String>,
    sending: SendingRules,
    readDictionary: DictionaryReader = ::readEntries
) {
    private val legacy = LegacyData(files)
    private val scratch = UpgradeScratch(cache)
    private val attempts = MigrationAttempts(state, File(files, IN_FLIGHT))
    private val notes = UpgradeNotes(state)
    private val progress = UpgradeProgress(state, legacy, notes, attempts, build)
    private val into = ImportedSettings(settings, state, sending, notes, history)
    private val takes = LegacyTakes(
        files,
        legacy,
        scratch,
        settings,
        state,
        progress,
        notes,
        into,
        secrets,
        history,
        statisticsStore,
        released,
        layoutName,
        skinNames,
        factoryPhrases,
        readDictionary
    )

    fun hasReleasedData(): Boolean = legacy.present()

    fun pending(): Boolean = progress.pending()

    fun settled(): Boolean = progress.settled()

    fun retry() = progress.retry()

    fun skipped(): Int = attempts.skippedRecords()

    fun unforsaken(): List<Category> = progress.unforsaken()

    fun held(category: Category): Int? = if (category == Category.PACKS) {
        runCatching { packsOnlyThere(legacy, files).count { isPackKind(it.parentFile!!) } }.getOrNull()
    } else {
        heldIn(category, legacy, scratch.directory)
    }

    fun forsake(category: Category) {
        progress.forsake(category)
        if (category == Category.PACKS) takes.listPacksKeptOut()
    }

    internal fun forgiveAfterUpdate() = progress.forgiveAfterUpdate()

    fun timesFailed(category: Category): Int = progress.timesFailed(category)

    internal fun paused(category: Category): Boolean = progress.paused(category)

    internal fun reopenFailed() = progress.reopenFailed()

    internal fun abandon(error: Throwable) = progress.abandon(error)

    fun failures(): Map<Category, String> = progress.failures()

    fun unsupported(): Set<String> {
        val skipped = attempts.skippedRecords()
        return if (skipped > 0) notes.listed() + Note(NoteKind.BATCH_SKIPPED, skipped).stored else notes.listed()
    }

    fun notices(): Set<String> = notes.notices()

    fun broughtTranslations(): Int = notes.broughtTranslations()

    fun broughtPhrases(): BroughtPhrases? {
        val coded = notes.counted(NoteKind.PHRASES_CODED)
        val common = notes.counted(NoteKind.PHRASES_COMMON)
        if (coded + common == 0) return null
        return BroughtPhrases(coded, common, into.mixesPhrasesIn())
    }

    fun importSettings() = takes.importSettings()

    fun importUsage(released: (String) -> Map<String, *>, recents: RecentItems, modes: AppModeRepository) =
        takes.importUsage(released, recents, modes)

    fun settleHelpcodeCopies() = takes.settleHelpcodeCopies()

    fun bringClipboard() = takes.bringClipboard()

    fun prepare(): List<Prepared> = synchronized(ONE_AT_A_TIME) { collect() }

    private fun collect(): List<Prepared> {
        progress.forgiveAfterUpdate()
        progress.openOrShelveCopies()
        if (!progress.pending() || !legacy.present()) return emptyList()
        attempts.resume()
        scratch.clear()
        runCatching(takes::listLeftBehind)
        return listOfNotNull(
            progress.attempt(Category.SECRETS) { takes.secrets() },
            progress.attempt(Category.WORDS) { takes.words() },
            progress.attempt(Category.PHRASES) { takes.shortcutPhrases() },
            progress.attempt(Category.COMMON_PHRASES) { takes.commonPhrases() },
            progress.attempt(Category.PENDING) { takes.pendingWords() },
            progress.attempt(Category.HELPCODES) { takes.helpcodes() },
            progress.attempt(Category.CLIPBOARD) { takes.clipboard() },
            progress.attempt(Category.TRANSLATIONS) { takes.translations() },
            progress.attempt(Category.SKINS) { takes.skinLibrary() },
            progress.attempt(Category.SKIN_CHOICES) { takes.skinChoices() },
            progress.attempt(Category.STATISTICS) { takes.statistics() },
            progress.attempt(Category.PACKS) { takes.packs() },
            progress.attempt(Category.DICTIONARIES) { takes.dictionaries() }
        )
    }

    fun stage(prepared: List<Prepared>, target: UserDataTarget) {
        for (item in prepared.filterNot { progress.done(it.category) }) {
            item.steps.forEachIndexed { index, step ->
                val piece = attemptPiece(item.category, index)
                if (step.file != null && !attempts.deadly(piece)) {
                    attempts.enter(piece)
                    runCatching { target.stage(step.file) }
                }
            }
        }
        attempts.leave()
    }

    fun application(prepared: List<Prepared>, target: UserDataTarget): PreparedRun =
        PreparedRun(prepared, target, progress, attempts, scratch)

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

    fun fileImport(bytes: ByteArray): ReleasedFileImport =
        ReleasedFileImport(bytes, files, scratch, settings, state, progress, notes, into, history, skinNames)
}
