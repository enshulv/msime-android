package app.msime.android.engine

internal class NativeHandle(private var value: Long) {
    @Synchronized
    fun <T> use(block: (Long) -> T): T = block(value)

    @Synchronized
    fun take(): Long = value.also { value = 0 }

    @Synchronized
    fun release(destroy: (Long) -> Unit) {
        val owned = take()
        if (owned != 0L) destroy(owned)
    }
}
