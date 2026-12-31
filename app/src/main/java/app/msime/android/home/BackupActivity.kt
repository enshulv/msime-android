package app.msime.android.home

import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import app.msime.android.R
import app.msime.android.data.RecentItems
import app.msime.android.data.backup.BackupContent
import app.msime.android.data.backup.BackupRepository
import app.msime.android.data.backup.BackupScratch
import app.msime.android.data.backup.Restore
import app.msime.android.data.backup.RestoreMode
import app.msime.android.services.Backups
import app.msime.android.services.SecretBindings
import app.msime.android.services.sync.SyncDevice
import app.msime.android.services.sync.SyncOutcome
import app.msime.android.services.sync.SyncSchedule
import app.msime.android.services.sync.SyncServices
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BackupActivity : DataPage(R.string.backup_title) {
    private val repository: BackupRepository by lazy {
        Backups.create(this, SecretBindings.open(this))
    }

    override fun build() {
        val missing = BackupContent.entries - repository.contents().toSet() - BackupContent.MODELS
        if (missing.isNotEmpty()) note(getString(R.string.backup_missing, contentNames(missing)))
        note(getString(R.string.backup_holds_skins))
        note(getString(R.string.backup_holds_packs))
        note(getString(R.string.backup_without_models))
        val files = card()
        action(files, R.string.backup_export, R.drawable.ic_design_upload) { pickDestination() }
        action(files, R.string.backup_import, R.drawable.ic_design_download) { backupPicker.launch(ANY_TYPE) }
        if (repository.importsDictionaries) {
            action(files, R.string.backup_import_windows) { windowsPicker.launch(ANY_TYPE) }
            action(files, R.string.backup_import_windows_sync) { listWindowsDevices() }
        }
        val reset = card()
        action(reset, R.string.backup_reset) {
            ask(getString(R.string.reset_confirm)) {
                repository.resetSettings()
                SyncSchedule.apply(this)
            }
        }
        if (repository.includesUserData) {
            action(reset, R.string.backup_clear) {
                ask(getString(R.string.clear_confirm)) {
                    ask(getString(R.string.clear_confirm_again)) {
                        val cleared = repository.clearUserData()
                        RecentItems(this).clear()
                        report(getString(if (cleared) R.string.clear_done else R.string.clear_incomplete))
                    }
                }
            }
        }
    }

    private val destinationPicker =
        registerForActivityResult(ActivityResultContracts.CreateDocument(ZIP)) { uri -> uri?.let { export(it) } }

    private val backupPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { import(it) } }

    private val windowsPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { ask(getString(R.string.windows_confirm)) { importWindowsFile(it) } }
    }

    private fun pickDestination() {
        val date = SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date())
        destinationPicker.launch("msime-backup-$date.zip")
    }

    private fun export(destination: Uri) = background(
        R.string.backup_working,
        {
            try {
                contentResolver.openOutputStream(destination, "wt")?.use { repository.export(it) }
            } catch (e: IOException) {
                null
            } catch (e: SecurityException) {
                null
            }
        }
    ) { report(describeExport(it)) }

    private fun import(source: Uri) = background(
        R.string.backup_working,
        { withCopy(source, Restore.NotStarted) { repository.restore(it, RestoreMode.FILE) } }
    ) { result ->
        if (result == Restore.WindowsBackup) {
            report("")
            ask(getString(R.string.windows_confirm)) { importWindowsFile(source) }
        } else {
            SyncSchedule.apply(this)
            report(describe(result))
        }
    }

    private fun importWindowsFile(source: Uri) = background(
        R.string.backup_working,
        { withCopy(source, null) { repository.importDictionaries(it) } }
    ) { report(if (it == null) getString(R.string.windows_failed) else describe(it)) }

    private fun <T> withCopy(source: Uri, failure: T, use: (File) -> T): T {
        val copy = BackupScratch(cacheDir).importCopy()
        return try {
            val input = contentResolver.openInputStream(source) ?: return failure
            input.use { from -> copy.outputStream().use { from.copyTo(it) } }
            use(copy)
        } catch (e: IOException) {
            failure
        } catch (e: SecurityException) {
            failure
        } finally {
            copy.delete()
        }
    }

    private fun listWindowsDevices() = background(
        R.string.sync_loading,
        { SyncServices.shared(this).windowsDevices() }
    ) { outcome ->
        report("")
        if (outcome is SyncOutcome.Done) {
            chooseDevice(outcome.value) { importFromSync(it) }
        } else {
            report(describeSync(outcome))
        }
    }

    private fun importFromSync(device: SyncDevice) = ask(getString(R.string.windows_confirm)) {
        background(R.string.backup_working, { SyncServices.shared(this).importWindows(device) }) { outcome ->
            report(if (outcome is SyncOutcome.Done) describe(outcome.value) else describeSync(outcome))
        }
    }

    private companion object {
        const val ZIP = "application/zip"
        val ANY_TYPE = arrayOf("*/*")
    }
}
