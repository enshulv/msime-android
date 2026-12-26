package app.msime.android.data.backup

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor
import java.util.concurrent.FutureTask

val mainEngineThread = Executor { task ->
    if (Looper.myLooper() == Looper.getMainLooper()) task.run() else Handler(Looper.getMainLooper()).post(task)
}

internal fun <T> Executor.await(action: () -> T): T {
    val task = FutureTask(action)
    execute(task)
    return task.get()
}
