package app.msime.android.services.voice.local

import app.msime.android.services.voice.Scheduler
import java.util.concurrent.Executor

private const val IDLE_RELEASE_MILLIS = 180_000L

class ResidentModel(private val runtime: AsrRuntime, private val work: Executor, private val scheduler: Scheduler) {
    private var request: LoadRequest? = null
    private var model: LoadedModel? = null
    private var users = 0
    private var releaseWhenIdle = false
    private var cancelIdleRelease: (() -> Unit)? = null

    fun acquire(wanted: LoadRequest): LoadedModel {
        stopIdleClock()
        val resident = model.takeIf { request == wanted } ?: run {
            unload()
            runtime.load(wanted).also {
                model = it
                request = wanted
            }
        }
        users++
        return resident
    }

    fun release() {
        users--
        if (users > 0) return
        if (releaseWhenIdle) {
            unload()
            return
        }
        cancelIdleRelease = scheduler.after(IDLE_RELEASE_MILLIS) {
            work.execute { if (users == 0) unload() }
        }
    }

    fun memoryTight() {
        if (users > 0) releaseWhenIdle = true else unload()
    }

    fun close() {
        unload()
    }

    private fun unload() {
        stopIdleClock()
        releaseWhenIdle = false
        model?.close()
        model = null
        request = null
    }

    private fun stopIdleClock() {
        cancelIdleRelease?.invoke()
        cancelIdleRelease = null
    }
}
