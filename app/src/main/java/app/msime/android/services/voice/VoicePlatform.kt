package app.msime.android.services.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.msime.android.resources.optionalResources
import app.msime.android.services.voice.local.InstalledModels
import app.msime.android.services.voice.local.LocalVoice
import app.msime.android.services.voice.local.installedAsrRuntime
import java.util.concurrent.Executor
import java.util.concurrent.Executors

fun mainLoopScheduler(): Scheduler {
    val handler = Handler(Looper.getMainLooper())
    return Scheduler { millis, action ->
        val task = Runnable(action)
        handler.postDelayed(task, millis)
        val cancel: () -> Unit = { handler.removeCallbacks(task) }
        cancel
    }
}

fun mainLoopExecutor(): Executor {
    val handler = Handler(Looper.getMainLooper())
    return Executor { task ->
        if (Looper.myLooper() == handler.looper) task.run() else handler.post(task)
    }
}

fun voiceWorkers(): Executor = Executors.newCachedThreadPool { Thread(it, "msime-voice-net").apply { isDaemon = true } }

fun localVoice(context: Context, scheduler: Scheduler): LocalVoice = LocalVoice(
    runtime = installedAsrRuntime(),
    installed = InstalledModels { optionalResources(context).ready(it)?.directory },
    cores = Runtime.getRuntime().availableProcessors(),
    work = Executors.newSingleThreadExecutor { Thread(it, "msime-voice-asr").apply { isDaemon = true } },
    scheduler = scheduler
)
