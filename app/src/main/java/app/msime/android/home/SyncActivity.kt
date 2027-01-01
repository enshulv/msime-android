package app.msime.android.home

import android.text.InputType
import android.text.format.Formatter
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.data.backup.Restore
import app.msime.android.services.OnlineFeature
import app.msime.android.services.SecretSave
import app.msime.android.services.sync.SecretState
import app.msime.android.services.sync.SyncDevice
import app.msime.android.services.sync.SyncOutcome
import app.msime.android.services.sync.SyncSchedule
import app.msime.android.services.sync.SyncServices
import app.msime.android.services.sync.modelsFailed
import app.msime.android.services.sync.needsConsent
import app.msime.android.settings.BooleanSetting
import app.msime.android.settings.IntSetting
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.StringSetting
import app.msime.android.settings.choose
import app.msime.android.settings.read
import app.msime.android.settings.ui.ConsentPrompts
import app.msime.android.theme.Ui
import java.text.DateFormat
import java.util.Date

class SyncActivity : DataPage(R.string.sync_title) {
    private val store by lazy { SettingsStore(this) }
    private val prompts by lazy { ConsentPrompts(this) }
    private val service by lazy { SyncServices.shared(this) }

    private val backend: String
        get() = store.choose(SettingKeys.SyncBackend)

    override fun build() {
        val general = card()
        general.addView(
            Ui.row(this, 0, getString(R.string.sync_enable), null, enableSwitch()) { toggle() }
        )
        choiceRow(general)
        prompts.addRows(general, listOf(OnlineFeature.SYNC), ::render)
        val chosen = backend
        if (chosen == "off") return
        section(R.string.sync_section_connection)
        val connection = card()
        if (chosen == "webdav") webDavFields(connection) else s3Fields(connection)
        action(connection, R.string.sync_test, R.drawable.ic_design_network_wifi) { test() }
        if (address().startsWith("http://", ignoreCase = true)) note(getString(R.string.sync_http_warning))
        section(R.string.sync_section_snapshots)
        val snapshots = card()
        action(snapshots, R.string.sync_upload, R.drawable.ic_design_upload) { upload() }
        action(snapshots, R.string.sync_devices, R.drawable.ic_design_refresh) { refresh() }
        optionFields(card())
        service.lastFailure()?.let {
            val time = DateFormat.getDateTimeInstance().format(Date(it.atMillis))
            val reason = if (it.needsConsent) getString(R.string.consent_needed) else it.reason
            val models = it.modelsFailed
            note(
                if (models == null) {
                    getString(R.string.sync_last_failure, time, reason)
                } else {
                    getString(R.string.sync_last_models_failure, time, models)
                }
            )
        }
    }

    private fun enabled() = store.read(SettingKeys.SyncEnabled)

    private fun address(): String = when (backend) {
        "webdav" -> store.read(SettingKeys.SyncWebdavUrl).orEmpty().trim()
        "s3" -> store.read(SettingKeys.SyncS3Endpoint).orEmpty().trim()
        else -> ""
    }

    private fun enableSwitch() = Ui.switchView(this).apply {
        isChecked = enabled()
        isClickable = false
    }

    private fun toggle() {
        if (enabled()) {
            save { store.setBool(SettingKeys.SyncEnabled.STORAGE, false) }
        } else {
            askConsent { save { store.setBool(SettingKeys.SyncEnabled.STORAGE, true) } }
        }
    }

    private fun askConsent(accepted: () -> Unit) {
        val offer = prompts.notices.offer(OnlineFeature.SYNC)
        val destination = offer.hosts.joinToString().ifEmpty { getString(R.string.not_filled) }
        val route = offer.proxy?.let { "\n" + getString(R.string.consent_via_proxy, it) }.orEmpty()
        ask(getString(R.string.sync_notice, destination, contentNames(service.contents())) + route) {
            if (prompts.notices.accept(offer)) accepted() else askConsent(accepted)
        }
    }

    private fun save(change: () -> Unit) {
        change()
        SyncSchedule.apply(this)
        render()
        if (prompts.notices.pending(OnlineFeature.SYNC)) {
            store.setBool(SettingKeys.SyncEnabled.STORAGE, false)
            SyncSchedule.apply(this)
            render()
            askConsent { save { store.setBool(SettingKeys.SyncEnabled.STORAGE, true) } }
        }
    }

    private fun choiceRow(card: LinearLayout) {
        val names = listOf(R.string.sync_backend_off, R.string.sync_backend_webdav, R.string.sync_backend_s3)
            .map { getString(it) }
        val current = SettingKeys.SyncBackend.VALUES.indexOf(backend)
        Ui.valueRow(card, this, getString(R.string.sync_backend), names[current]) {
            AlertDialog.Builder(this)
                .setSingleChoiceItems(names.toTypedArray(), current) { dialog, index ->
                    dialog.dismiss()
                    save { store.setString(SettingKeys.SyncBackend.STORAGE, SettingKeys.SyncBackend.VALUES[index]) }
                }
                .show()
        }
    }

    private fun webDavFields(card: LinearLayout) {
        textRow(card, R.string.sync_webdav_url, SettingKeys.SyncWebdavUrl)
        textRow(card, R.string.sync_webdav_username, SettingKeys.SyncWebdavUsername)
        secretRow(card, R.string.sync_webdav_password, SecretKeys.SyncWebdavPassword.KEY)
    }

    private fun s3Fields(card: LinearLayout) {
        textRow(card, R.string.sync_s3_endpoint, SettingKeys.SyncS3Endpoint)
        textRow(card, R.string.sync_s3_bucket, SettingKeys.SyncS3Bucket)
        textRow(card, R.string.sync_s3_region, SettingKeys.SyncS3Region)
        textRow(card, R.string.sync_s3_prefix, SettingKeys.SyncS3Prefix)
        switchRow(
            card,
            R.string.sync_s3_path_style,
            SettingKeys.SyncS3PathStyle
        )
        secretRow(card, R.string.sync_s3_access_key, SecretKeys.SyncS3AccessKey.KEY)
        secretRow(card, R.string.sync_s3_secret_key, SecretKeys.SyncS3SecretKey.KEY)
    }

    private fun optionFields(card: LinearLayout) {
        numberRow(
            card,
            R.string.sync_interval,
            SettingKeys.SyncAutoUploadMinutes
        ) {
            if (it <=
                0
            ) {
                0
            } else {
                it.coerceIn(SettingKeys.SyncAutoUploadMinutes.MIN, SettingKeys.SyncAutoUploadMinutes.MAX)
            }
        }
        numberRow(
            card,
            R.string.sync_keep,
            SettingKeys.SyncKeepSnapshots
        ) { it.coerceIn(SettingKeys.SyncKeepSnapshots.MIN, SettingKeys.SyncKeepSnapshots.MAX) }
        switchRow(card, R.string.sync_models, SettingKeys.SyncIncludeModels, modelsNote())
        switchRow(card, R.string.sync_skins, SettingKeys.SyncIncludeSkins, getString(R.string.sync_skins_note))
        note(getString(R.string.sync_without_packs))
    }

    private fun modelsNote(): String {
        val bytes = service.modelBytes()
        if (bytes == 0L) return getString(R.string.sync_models_none)
        return getString(R.string.sync_models_note, Formatter.formatFileSize(this, bytes))
    }

    private fun switchRow(card: LinearLayout, title: Int, setting: BooleanSetting, note: String? = null) {
        card.addView(
            Ui.switchRow(this, getString(title), note, store.read(setting)) {
                save { store.setBool(setting.storage, it) }
            }
        )
    }

    private fun textRow(card: LinearLayout, title: Int, setting: StringSetting) {
        val value = store.read(setting).orEmpty()
        Ui.valueRow(card, this, getString(title), value.ifEmpty { getString(R.string.not_filled) }) {
            prompt(title, value, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI) {
                save { store.setString(setting.storage, it.trim()) }
            }
        }
    }

    private fun numberRow(card: LinearLayout, title: Int, setting: IntSetting, bound: (Int) -> Int) {
        val value = store.read(setting)
        Ui.valueRow(card, this, getString(title), value.toString()) {
            prompt(title, value.toString(), InputType.TYPE_CLASS_NUMBER) { text ->
                text.trim().toIntOrNull()?.let { number -> save { store.setInt(setting.storage, bound(number)) } }
            }
        }
    }

    private fun secretRow(card: LinearLayout, title: Int, key: String) {
        val state = getString(
            when (service.secretState(key)) {
                SecretState.EMPTY -> R.string.sync_secret_empty
                SecretState.FILLED -> R.string.sync_secret_filled
                SecretState.UNREADABLE -> R.string.sync_secret_unreadable
                SecretState.OTHER_ADDRESS -> R.string.secret_other_address
            }
        )
        Ui.valueRow(card, this, getString(title), state) {
            val type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            val shownHost = service.secretTarget(key)
            val note = shownHost?.let { getString(R.string.secret_goes_to, it) }
            prompt(title, "", type, note) {
                val saved = service.saveSecret(key, it, shownHost)
                render()
                when (saved) {
                    SecretSave.SAVED -> Unit

                    SecretSave.NOT_SAVED -> report(getString(R.string.sync_secret_not_saved))

                    SecretSave.ADDRESS_CHANGED -> report(
                        getString(
                            R.string.secret_address_changed,
                            service.secretTarget(key) ?: getString(R.string.not_set)
                        )
                    )
                }
            }
        }
    }

    private fun prompt(title: Int, value: String, type: Int, note: String? = null, accept: (String) -> Unit) {
        val input = EditText(this)
        input.inputType = type
        input.setText(value)
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(note)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ -> accept(input.text.toString()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun test() = background(R.string.sync_testing, { service.test() }) { outcome ->
        report(if (outcome is SyncOutcome.Done) describeConnection(outcome.value) else describeSync(outcome))
    }

    private fun upload() = background(R.string.sync_uploading, { service.upload() }) { outcome ->
        render()
        report(describeUpload(outcome))
    }

    private fun refresh() = background(R.string.sync_loading, { service.devices() }) { outcome ->
        report("")
        if (outcome is SyncOutcome.Done) {
            chooseDevice(outcome.value) { restore(it) }
        } else {
            report(describeSync(outcome))
        }
    }

    private fun restore(device: SyncDevice) = ask(getString(R.string.sync_restore_confirm, device.name)) {
        background(R.string.sync_restoring, { service.restore(device) }) { outcome ->
            if (outcome !is SyncOutcome.Done) {
                report(describeSync(outcome))
            } else {
                val summary = describe(outcome.value)
                report(summary)
                val waiting = (outcome.value as? Restore.Done)?.modelsWaiting ?: 0L
                if (waiting > 0) offerModels(device, summary, waiting)
            }
        }
    }

    private fun offerModels(device: SyncDevice, summary: String, bytes: Long) {
        val later = if (device.isSelf) {
            getString(R.string.sync_models_later_self)
        } else {
            getString(R.string.sync_models_later, device.name)
        }
        askForModels(bytes, { downloadModels(device, summary) }) { report("$summary\n$later") }
    }

    private fun downloadModels(device: SyncDevice, summary: String) =
        background(R.string.sync_models_downloading, { service.restoreModels(device) }) { outcome ->
            val result = if (outcome is SyncOutcome.Done) describeModels(outcome.value) else describeSync(outcome)
            report("$summary\n$result")
        }
}
