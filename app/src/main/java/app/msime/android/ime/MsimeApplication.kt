package app.msime.android.ime

import app.msime.android.credentials.CredentialEditor
import app.msime.android.settings.SettingsStore
import app.msime.android.upgrade.SecretSaver
import app.msime.android.upgrade.UpgradingApplication

open class MsimeApplication : UpgradingApplication() {
    override val secrets = SecretSaver { id, oldAddress, secret ->
        saveReleasedSecret(CredentialEditor.open(this), SettingsStore(this), id, oldAddress, secret)
    }

    override val sending get() = releasedSendingRules(this)
}
