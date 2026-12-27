package app.msime.android.upgrade

import android.content.SharedPreferences
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.ReleasedEdition
import app.msime.android.settings.markEditionImported
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import java.io.File

class ReleasedFileImport internal constructor(
    private val bytes: ByteArray,
    private val files: File,
    private val scratch: UpgradeScratch,
    private val settings: SharedPreferences,
    private val state: SharedPreferences,
    private val progress: UpgradeProgress,
    private val notes: UpgradeNotes,
    private val into: ImportedSettings,
    private val history: () -> ClipboardHistory,
    private val skinNames: SkinNames
) {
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
        scratch.clear()
    }

    private fun abandon() {
        steps.clear()
        result = ImportResult.FAILED
        scratch.clear()
    }

    private fun plan(export: Export, target: UserDataTarget) {
        scratch.clear()
        val lists = scratch.wordLists("export", export.ranked)
        val snapshots = scratch.snapshots("export", export.records)
        for (file in lists + snapshots) target.stage(file)
        val skins = backupSkins(export)
        steps.add {
            into.writeSettings(export.values, export.privacy)
            if (!progress.done(Category.SETTINGS)) into.replace(export.replacement)
            skins?.let(::adopt)
            notes.list(export.notes.toList())
            notes.noteCount(NoteKind.PHRASES_CODED, export.codedPhrases)
            notes.noteCount(NoteKind.PHRASES_COMMON, export.commonPhrases)
            if (export.codedPhrases > 0) into.reopenPhrasesToCandidates()
            if (export.phrasesKeptApart && export.codedPhrases == 0 && export.commonPhrases > 0) {
                into.keepPhrasesOutOfCandidates()
            }
        }
        for (file in lists) steps.add { stored = stored && target.importWords(file) }
        for (file in snapshots) steps.add { stored = stored && target.merge(file) }
        if (export.clipboard.isNotEmpty()) steps.add { into.adoptClipboard(export.clipboard) }
        steps.add {
            notes.noteBuiltIn(snapshots.sumOf(target::builtInNow))
            edition = export.edition
            result = ImportResult.FAILED
            awaitingSeal = true
        }
    }

    private class BackupSkins(val looks: Map<Boolean, Look>, val brought: Int, val missed: String)

    private fun backupSkins(export: Export): BackupSkins? {
        val preferences = export.skinPreferences ?: return null
        val library = appSkins(files)
        val outcome = export.skins?.let { library.importAll(it, skinNames.copySuffix) }
        val choices = bringChoices(preferences, library, skinNames, outcome?.ids.orEmpty())
        val unread = export.skins != null && outcome == null
        val missed = if (unread) "?" else ((outcome?.failed ?: 0) + choices.skipped).toString()
        return BackupSkins(choices.looks, outcome?.let { it.added + it.skipped } ?: 0, missed)
    }

    private fun adopt(skins: BackupSkins) {
        check(SkinChoice(settings, appSkins(files)::design).adopt(skins.looks))
        if (skins.missed != "0") notes.list(listOf(Note(NoteKind.BACKUP_SKINS, skins.missed)))
        if (skins.brought > 0) notes.note(Note(NoteKind.BACKUP_SKINS_BROUGHT, skins.brought))
    }
}
