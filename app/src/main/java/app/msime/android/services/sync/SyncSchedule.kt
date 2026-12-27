package app.msime.android.services.sync

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose
import app.msime.android.settings.read

private const val JOB_ID = 0x5359
private const val SHORTEST_MINUTES = 15

internal fun uploadIntervalMinutes(stored: Int): Int = when {
    stored <= 0 -> 0
    else -> stored.coerceIn(SHORTEST_MINUTES, SettingKeys.SyncAutoUploadMinutes.MAX)
}

object SyncSchedule {
    fun apply(context: Context) {
        val settings = SettingsStore(context)
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val enabled = settings.read(SettingKeys.SyncEnabled)
        val backend = settings.choose(SettingKeys.SyncBackend)
        val minutes = uploadIntervalMinutes(
            settings.read(SettingKeys.SyncAutoUploadMinutes)
        )
        if (!enabled || backend == SettingKeys.SyncBackend.DEFAULT || minutes == 0) {
            scheduler.cancel(JOB_ID)
            return
        }
        val models =
            settings.read(SettingKeys.SyncIncludeModels)
        val network = if (models) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
        scheduler.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, SyncJobService::class.java))
                .setPeriodic(minutes * 60_000L)
                .setRequiredNetworkType(network)
                .setPersisted(true)
                .build()
        )
    }
}
