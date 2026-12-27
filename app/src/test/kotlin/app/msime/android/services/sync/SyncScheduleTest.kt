@file:Suppress("DEPRECATION")

package app.msime.android.services.sync

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncScheduleTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val scheduler get() = context.getSystemService(JobScheduler::class.java)

    private fun apply(vararg settings: Pair<String, Any>): JobInfo? {
        val edit = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE).edit().clear()
        for ((key, value) in settings) {
            when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                else -> edit.putString(key, value as String)
            }
        }
        edit.commit()
        SyncSchedule.apply(context)
        return scheduler.allPendingJobs.singleOrNull()
    }

    private val on = arrayOf<Pair<String, Any>>("sync.enabled" to true, "sync.backend" to "webdav")

    @Test
    fun someoneWhoNeverSwitchedSyncOnHasNothingLeftForTheNextBoot() {
        assertNull(apply())
    }

    @Test
    fun anEnabledIntervalSchedulesAPersistedNetworkJob() {
        val job = apply(*on, "sync.auto_upload_minutes" to 30)!!
        assertEquals(30 * 60_000L, job.intervalMillis)
        assertTrue(job.isPersisted)
        assertEquals(JobInfo.NETWORK_TYPE_ANY, job.networkType)
    }

    @Test
    fun theModelSwitchDoesNotMakeUserDataWaitForAnUnmeteredNetwork() {
        val job = apply(*on, "sync.auto_upload_minutes" to 1, "sync.include_models" to true)!!
        assertEquals(15 * 60_000L, job.intervalMillis)
        assertEquals(JobInfo.NETWORK_TYPE_ANY, job.networkType)
    }

    @Test
    fun switchingSyncOffOrToManualCancelsTheJob() {
        apply(*on, "sync.auto_upload_minutes" to 30)
        assertNull(apply(*on, "sync.auto_upload_minutes" to 0))
        apply(*on, "sync.auto_upload_minutes" to 30)
        assertNull(apply("sync.enabled" to false, "sync.backend" to "webdav", "sync.auto_upload_minutes" to 30))
        assertNull(apply("sync.enabled" to true, "sync.backend" to "off", "sync.auto_upload_minutes" to 30))
    }
}
