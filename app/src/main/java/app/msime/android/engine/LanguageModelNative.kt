package app.msime.android.engine

import app.msime.android.core.MsimeEngine

class LanguageModel private constructor(handle: Long) : AutoCloseable {
    private val owned = NativeHandle(handle)

    internal fun take(): Long = owned.take()

    override fun close() = owned.release(LanguageModelNative::nativeFree)

    companion object {
        fun open(path: String): LanguageModel? {
            System.loadLibrary("msime")
            val handle = LanguageModelNative.nativeOpen(path)
            return if (handle != 0L) LanguageModel(handle) else null
        }
    }
}

private object LanguageModelNative {
    @JvmStatic external fun nativeOpen(path: String): Long

    @JvmStatic external fun nativeFree(model: Long)

    @JvmStatic external fun nativeAttach(session: Long, model: Long)
}

fun MsimeEngine.useLanguageModel(model: LanguageModel?) {
    withHandle { session -> LanguageModelNative.nativeAttach(session, model?.take() ?: 0) }
    listChanged()
}
