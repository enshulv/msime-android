package app.msime.android.engine

internal object EngineWrites {
    @Volatile var observer: ((String) -> Unit)? = null

    inline fun record(line: () -> String) {
        observer?.invoke(line())
    }
}
