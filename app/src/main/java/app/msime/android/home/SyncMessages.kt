package app.msime.android.home

import android.app.Activity
import android.text.format.Formatter
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.data.backup.Written
import app.msime.android.services.sync.ConnectionStatus
import app.msime.android.services.sync.Remote
import app.msime.android.services.sync.SyncDevice
import app.msime.android.services.sync.SyncOutcome
import java.text.DateFormat
import java.util.Date

internal fun Activity.describeSync(outcome: SyncOutcome<*>): String = when (outcome) {
    is SyncOutcome.Done -> ""

    SyncOutcome.Disabled -> getString(R.string.sync_disabled)

    SyncOutcome.Busy -> getString(R.string.sync_busy)

    is SyncOutcome.Missing -> getString(
        R.string.sync_missing,
        outcome.keys.joinToString(getString(R.string.data_list_separator)) {
            fieldName(it)
        }
    )

    is SyncOutcome.Failed -> getString(R.string.sync_failed, describeFailure(outcome.failure))

    SyncOutcome.LocalFailure -> getString(R.string.sync_failed_local)

    SyncOutcome.BadAddress -> getString(R.string.sync_wrong_address)

    is SyncOutcome.ListStale -> getString(R.string.sync_list_stale, describeFailure(outcome.failure))
}

internal fun Activity.describeUpload(outcome: SyncOutcome<Written>): String = when {
    outcome !is SyncOutcome.Done -> describeSync(outcome)

    else -> listOfNotNull(
        outcome.value.skinsLeftOut.takeIf { it > 0 }?.let { getString(R.string.sync_uploaded_without_skins, it) }
            ?: getString(R.string.sync_uploaded),
        outcome.value.modelsFailed.takeIf { it > 0 }?.let { getString(R.string.sync_models_failed, it) }
    ).joinToString("\n")
}

internal fun Activity.askForModels(bytes: Long, download: () -> Unit, skip: () -> Unit) {
    AlertDialog.Builder(this)
        .setMessage(getString(R.string.sync_models_offer, Formatter.formatFileSize(this, bytes)))
        .setPositiveButton(R.string.sync_models_download) { _, _ -> download() }
        .setNegativeButton(R.string.sync_models_skip) { _, _ -> skip() }
        .setOnCancelListener { skip() }
        .show()
}

internal fun Activity.describeConnection(status: ConnectionStatus): String = when (status) {
    ConnectionStatus.Connected -> getString(R.string.sync_connected)

    ConnectionStatus.WillCreate -> getString(R.string.sync_will_create)

    ConnectionStatus.Unauthorized -> getString(R.string.sync_unauthorized)

    is ConnectionStatus.WrongAddress -> status.region?.let { getString(R.string.sync_wrong_region, it) }
        ?: getString(R.string.sync_wrong_address)

    is ConnectionStatus.Failed -> getString(R.string.sync_failed, describeFailure(status.failure))
}

private fun Activity.describeFailure(failure: Remote.Failed): String = if (failure.needsConsent) {
    getString(R.string.consent_needed)
} else if (failure.otherAddress) {
    getString(R.string.secret_other_address)
} else {
    listOfNotNull(failure.status?.let { "HTTP $it" }, failure.kind?.name, failure.detail.ifEmpty { null })
        .joinToString(" ")
}

internal fun Activity.fieldName(key: String): String {
    val id = resources.getIdentifier(key.replace('.', '_'), "string", packageName)
    return if (id == 0) key else getString(id)
}

internal fun Activity.chooseDevice(devices: List<SyncDevice>, onChosen: (SyncDevice) -> Unit) {
    if (devices.isEmpty()) {
        AlertDialog.Builder(this).setMessage(R.string.sync_no_devices)
            .setPositiveButton(android.R.string.ok, null).show()
        return
    }
    val format = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    val labels = devices.map { device ->
        val self = if (device.isSelf) getString(R.string.sync_self_suffix, getString(R.string.sync_this_device)) else ""
        "${device.name}$self\n${format.format(Date(device.uploadedSeconds * 1000))}  ${device.size / 1024} KB"
    }
    AlertDialog.Builder(this)
        .setItems(labels.toTypedArray()) { _, index -> onChosen(devices[index]) }
        .setNegativeButton(android.R.string.cancel, null)
        .show()
}
