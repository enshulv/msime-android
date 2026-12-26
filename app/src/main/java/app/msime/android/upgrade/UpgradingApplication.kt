package app.msime.android.upgrade

import app.msime.android.data.AppModeRepository
import app.msime.android.data.AppStartup
import app.msime.android.settings.RecentItems
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.releasedPreferences
import java.io.File

abstract class UpgradingApplication : AppStartup() {
    protected abstract val secrets: SecretSaver

    protected abstract val sending: SendingRules

    override fun onCreate() {
        super.onCreate()
        val upgrade = releasedUpgrade(this, secrets, sending)
        upgrade.importSettings()
        upgrade.importUsage(releasedPreferences(this), RecentItems(this), AppModeRepository.of(this))
        File(cacheDir, "upgrade").deleteRecursively()
        UpgradeRunner.start(this, upgrade)
    }
}
