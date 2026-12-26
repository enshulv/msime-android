package app.msime.android.ime

import java.util.concurrent.Executor

class LanguageModelLoader<T : AutoCloseable>(
    private val background: Executor,
    private val main: Executor,
    private val path: () -> String?,
    private val open: (String) -> T?,
    private val attach: (T?) -> Unit
) : AutoCloseable {
    private var generation = 0

    fun refresh() {
        val requested = ++generation
        val source = path()
        if (source == null) {
            attach(null)
            return
        }
        background.execute {
            val model = open(source)
            main.execute {
                if (requested == generation) attach(model) else model?.close()
            }
        }
    }

    override fun close() {
        generation++
    }
}
