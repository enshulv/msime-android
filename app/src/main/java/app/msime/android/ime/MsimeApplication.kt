package app.msime.android.ime

import android.content.Context
import app.msime.android.credentials.CredentialEditor
import app.msime.android.settings.ReleasedGapSource
import app.msime.android.settings.ReleasedGaps
import app.msime.android.settings.SettingsStore
import app.msime.android.upgrade.SecretSaver
import app.msime.android.upgrade.UpgradingApplication

open class MsimeApplication :
    UpgradingApplication(),
    ReleasedGapSource {
    override fun releasedGaps(context: Context): ReleasedGaps = releasedGapsOf(context)

    override val secrets = SecretSaver { id, oldAddress, secret ->
        saveReleasedSecret(CredentialEditor.open(this), SettingsStore(this), id, oldAddress, secret)
    }

    override val sending get() = releasedSendingRules(this)
}
