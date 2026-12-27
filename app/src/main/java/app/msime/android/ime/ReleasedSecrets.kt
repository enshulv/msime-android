package app.msime.android.ime

import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.net.hostOf
import app.msime.android.services.SecretSave
import app.msime.android.services.saveSecret
import app.msime.android.services.secretAddress
import app.msime.android.settings.SettingsStore
import java.io.IOException

fun saveReleasedSecret(
    editor: CredentialEditor,
    settings: SettingsStore,
    id: String,
    oldAddress: String,
    secret: String
): Boolean {
    if (editor.status(id) is CredentialStatus.Filled) return true
    val host = secretAddress(id, settings)?.let(::hostOf) ?: return false
    if (oldAddress.isNotBlank() && hostOf(oldAddress) != host) return false
    val saved = editor.saveSecret(id, secret, host, settings)
    if (saved != SecretSave.SAVED) throw IOException("the credential store did not take $id")
    return true
}
