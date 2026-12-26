package app.msime.android.services

import android.content.Context
import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.data.backup.Refill
import app.msime.android.data.backup.SecretsPort
import app.msime.android.net.belongsTo
import app.msime.android.net.hostOf
import app.msime.android.settings.SettingsStore

class SecretBindings(
    private val credentials: CredentialEditor,
    private val settings: SettingsStore,
    private val addresses: Map<String, (SettingsStore) -> String> = SECRET_ADDRESSES
) : SecretsPort {
    override fun needRefill(): List<Refill> = addresses
        .filter { (id, _) -> filled(id)?.let { !matches(id, it) } == true }
        .map { (id, address) -> Refill(id, hostOf(address(settings))) }

    fun save(id: String, value: String, shownHost: String?): SecretSave =
        credentials.saveSecret(id, value, shownHost, settings)

    fun target(id: String): String? = addresses[id]?.invoke(settings)?.let(::hostOf)

    fun matches(id: String, status: CredentialStatus.Filled): Boolean =
        status.belongsTo(addresses[id]?.invoke(settings).orEmpty())

    private fun filled(id: String) = credentials.status(id) as? CredentialStatus.Filled

    companion object {
        fun open(context: Context) = SecretBindings(CredentialEditor.open(context), SettingsStore(context))

        fun bucketAddress(endpoint: String, bucket: String, pathStyle: Boolean): String =
            s3Address(endpoint, bucket, pathStyle)
    }
}
