package app.msime.android.home

import android.content.Context
import app.msime.android.R
import app.msime.android.data.backup.ArchiveProblem
import app.msime.android.data.backup.BackupContent
import app.msime.android.data.backup.DictionaryImport
import app.msime.android.data.backup.ModelCounts
import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.RestoreStep
import app.msime.android.data.backup.Written
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.skin.MAX_SKINS

internal fun Context.contentNames(contents: Collection<BackupContent>): String =
    contents.joinToString(getString(R.string.data_list_separator)) {
        getString(
            when (it) {
                BackupContent.SETTINGS -> R.string.content_settings
                BackupContent.USER_WORDS -> R.string.content_user_words
                BackupContent.STATISTICS -> R.string.content_statistics
                BackupContent.CUSTOM_FILES -> R.string.content_custom_files
                BackupContent.SKINS -> R.string.content_skins
                BackupContent.PACKS -> R.string.content_packs
                BackupContent.DICTIONARY -> R.string.content_dictionary
                BackupContent.MODELS -> R.string.content_models
            }
        )
    }

internal fun Context.describeExport(written: Written?): String {
    if (written == null) return getString(R.string.backup_export_failed)
    val short = mutableListOf<String>()
    if (written.skinsLeftOut > 0) {
        short.add(getString(R.string.backup_exported_without_skins, written.skinsLeftOut))
    }
    if (written.packsLeftOut > 0) {
        short.add(getString(R.string.backup_exported_without_packs, written.packsLeftOut))
    }
    return if (short.isEmpty()) getString(R.string.backup_exported) else short.joinToString("\n")
}

internal fun Context.describe(result: Restore): String = when (result) {
    is Restore.Done -> {
        val lines = mutableListOf(getString(R.string.backup_import_done))
        if (result.failed.isNotEmpty()) {
            val names = result.failed.joinToString(getString(R.string.data_list_separator)) { getString(stepName(it)) }
            lines.add(getString(R.string.backup_import_partial, names))
        }
        if (result.keptOff.isNotEmpty()) {
            lines.add(
                getString(
                    R.string.backup_kept_off,
                    result.keptOff.joinToString(getString(R.string.data_list_separator))
                )
            )
        }
        if (result.turnedOff.isNotEmpty()) {
            val names = result.turnedOff.joinToString(getString(R.string.data_list_separator))
            lines.add(getString(R.string.backup_turned_off, names))
        }
        if (result.skins.failed > 0) lines.add(getString(R.string.backup_skins_unread, result.skins.failed))
        if (result.skins.full > 0) {
            lines.add(getString(R.string.backup_skins_over_limit, result.skins.full, MAX_SKINS))
        }
        if (result.packs.skipped > 0) lines.add(getString(R.string.backup_packs_skipped, result.packs.skipped))
        if (result.packs.kept > 0) lines.add(getString(R.string.backup_packs_kept, result.packs.kept))
        if (result.packs.off > 0) lines.add(getString(R.string.backup_packs_off, result.packs.off))
        lines.addAll(modelLines(result.models))
        if (result.proxyIgnored) lines.add(getString(R.string.backup_proxy_ignored))
        if (result.refill.isNotEmpty()) {
            val names = result.refill.joinToString(getString(R.string.data_list_separator)) { refill ->
                val title =
                    LocalizedCatalog.entries(this@describe).firstOrNull { it.key == refill.id }?.title ?: refill.id
                getString(R.string.backup_refill_item, title, refill.host ?: getString(R.string.not_filled))
            }
            lines.add(getString(R.string.backup_refill_secrets, names))
        }
        lines.add(getString(R.string.backup_copy_at, result.copy.path))
        lines.joinToString("\n")
    }

    is Restore.Rejected -> getString(R.string.backup_rejected, getString(problemName(result.problem)))

    Restore.NotStarted -> getString(R.string.backup_not_started)

    Restore.WindowsBackup -> getString(R.string.windows_confirm)
}

internal fun Context.describe(result: DictionaryImport): String = getString(
    when (result) {
        DictionaryImport.DONE -> R.string.windows_imported
        DictionaryImport.PARTIAL -> R.string.windows_partly_imported
        DictionaryImport.NO_DICTIONARY -> R.string.windows_no_dictionary
        DictionaryImport.FAILED -> R.string.windows_failed
    }
)

internal fun Context.describeModels(counts: ModelCounts): String =
    modelLines(counts).ifEmpty { listOf(getString(R.string.backup_models_done)) }.joinToString("\n")

private fun Context.modelLines(counts: ModelCounts): List<String> = listOfNotNull(
    counts.failed.takeIf { it > 0 }?.let { getString(R.string.backup_models_failed, it) },
    counts.noSpace.takeIf { it > 0 }?.let { getString(R.string.backup_models_no_space, it) },
    counts.unknown.takeIf { it > 0 }?.let { getString(R.string.backup_models_unknown, it) },
    counts.busy.takeIf { it > 0 }?.let { getString(R.string.backup_models_busy, it) },
    getString(R.string.backup_models_unlisted).takeIf { counts.unlisted }
)

private fun stepName(step: RestoreStep) = when (step) {
    RestoreStep.SETTINGS -> R.string.backup_step_settings
    RestoreStep.USER_DATA -> R.string.backup_step_user_data
    RestoreStep.STATISTICS -> R.string.backup_step_statistics
    RestoreStep.FILES -> R.string.backup_step_files
    RestoreStep.DICTIONARY -> R.string.backup_step_dictionary
    RestoreStep.SKINS -> R.string.backup_step_skins
    RestoreStep.PACKS -> R.string.backup_step_packs
    RestoreStep.MODELS -> R.string.content_models
}

private fun problemName(problem: ArchiveProblem) = when (problem) {
    ArchiveProblem.NOT_ARCHIVE, ArchiveProblem.NO_MANIFEST, ArchiveProblem.UNKNOWN_FORMAT ->
        R.string.backup_reason_not_archive

    ArchiveProblem.MISMATCH, ArchiveProblem.BAD_PATH, ArchiveProblem.BAD_SETTINGS -> R.string.backup_reason_damaged

    ArchiveProblem.NEWER_VERSION -> R.string.backup_reason_newer

    ArchiveProblem.TOO_MANY, ArchiveProblem.TOO_LARGE -> R.string.backup_reason_too_large

    ArchiveProblem.NO_SPACE -> R.string.backup_reason_no_space
}
