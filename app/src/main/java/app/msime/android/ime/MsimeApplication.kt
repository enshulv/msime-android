package app.msime.android.ime

import android.content.Context
import app.msime.android.credentials.CredentialEditor
import app.msime.android.data.backup.PacksPort
import app.msime.android.data.backup.PacksSource
import app.msime.android.data.backup.SkinsPort
import app.msime.android.data.backup.SkinsSource
import app.msime.android.home.PackBackup
import app.msime.android.home.SkinBackup
import app.msime.android.settings.ReleasedGapSource
import app.msime.android.settings.ReleasedGaps
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.TraditionalPages
import app.msime.android.upgrade.SecretSaver
import app.msime.android.upgrade.UpgradingApplication

open class MsimeApplication :
    UpgradingApplication(),
    ReleasedGapSource,
    SkinsSource,
    PacksSource {
    override val skins: SkinsPort get() = SkinBackup(this)

    override val packs: PacksPort get() = PackBackup(filesDir)

    override fun onCreate() {
        super.onCreate()
        TraditionalPages.register(this)
    }

    override fun releasedGaps(context: Context): ReleasedGaps = releasedGapsOf(context)

    override val secrets = SecretSaver { id, oldAddress, secret ->
        saveReleasedSecret(CredentialEditor.open(this), SettingsStore(this), id, oldAddress, secret)
    }

    override val sending get() = releasedSendingRules(this)
}
