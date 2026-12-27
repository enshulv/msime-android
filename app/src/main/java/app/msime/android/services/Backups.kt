package app.msime.android.services

import android.content.Context
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.backup.BackupLocations
import app.msime.android.data.backup.BackupRepository
import app.msime.android.data.backup.BackupScratch
import app.msime.android.data.backup.DictionaryBackup
import app.msime.android.data.backup.PacksSource
import app.msime.android.data.backup.SecretsPort
import app.msime.android.data.backup.SkinsSource
import app.msime.android.data.backup.StatisticsBackup
import app.msime.android.data.backup.UserDataBackup
import app.msime.android.data.backup.mainEngineThread
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.resources.optionalResources
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import app.msime.android.settings.read
import java.io.File

object Backups {
    fun create(context: Context, secrets: SecretsPort): BackupRepository {
        val application = context.applicationContext
        return BackupRepository(
            SettingsTransfer(
                SettingsStore(application),
                NetworkNotices(application),
                LocalizedCatalog.entries(application)
            ),
            BackupLocations(
                application.filesDir,
                BackupScratch(application.cacheDir).directory
            ),
            secrets = secrets,
            userData = UserDataBackup(
                AssetInstaller.userDataDir(application),
                mainEngineThread,
                AssetInstaller.userDictFile(application)
            ),
            statistics = StatisticsBackup(StatisticsStore(application)),
            dictionaries = DictionaryBackup(
                { dictionaryEngine(application) },
                { wubiVersion(application) },
                mainEngineThread
            ),
            skins = (application as? SkinsSource)?.skins,
            packs = (application as? PacksSource)?.packs,
            models = ModelBackup(optionalResources(application))
        )
    }

    internal fun dictionaryEngine(context: Context): MsimeEngine = MsimeEngine().apply {
        BundledDictionaries.open(this, context)
        BundledDictionaries.loadWubi(this, context, wubiVersion(context))
    }

    private fun wubiVersion(context: Context): Int = BundledDictionaries.wubiVersion(
        SettingsStore(context).read(SettingKeys.InputWubiSchema)
    )
}
