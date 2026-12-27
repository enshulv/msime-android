package app.msime.android.upgrade

import android.content.Context
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.core.AssetInstaller
import app.msime.android.data.statistics.StatisticsStore
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.releasedPreferences
import app.msime.android.settings.upgradeRecords

fun releasedUpgrade(context: Context, secrets: SecretSaver, sending: SendingRules): LegacyUpgrade = LegacyUpgrade(
    context.filesDir,
    context.cacheDir,
    SettingsStore(context).raw(),
    upgradeRecords(context),
    secrets,
    { ClipboardHistory(context) },
    { StatisticsStore(context) },
    releasedPreferences(context),
    context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode,
    context.getString(R.string.released_data_layout_name),
    SkinNames(
        context.getString(R.string.released_data_current_skin_name),
        context.getString(R.string.released_data_skin_copy_suffix)
    ),
    context.resources.getStringArray(R.array.released_factory_phrases).toSet(),
    sending
)

fun releasedDataTarget(context: Context): UserDataTarget {
    AssetInstaller.installIfNeeded(context)
    return EngineTarget(context)
}
