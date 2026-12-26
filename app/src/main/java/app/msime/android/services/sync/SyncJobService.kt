package app.msime.android.services.sync

import android.app.job.JobParameters
import android.app.job.JobService
import kotlin.concurrent.thread

class SyncJobService : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val service = SyncServices.shared(this)
        thread(name = "msime-sync") {
            service.upload(automatic = true)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        SyncServices.shared(this).cancel()
        return false
    }
}
