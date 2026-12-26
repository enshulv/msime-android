package app.msime.android.engine

import java.io.File

val handwritingAvailable: Boolean by lazy {
    try {
        System.loadLibrary("msime")
        true
    } catch (e: UnsatisfiedLinkError) {
        false
    }
}

private object HandwritingNative {
    @JvmStatic external fun nativeOpen(path: String): Long

    @JvmStatic external fun nativeClose(handle: Long)

    @JvmStatic external fun nativeRecognize(
        handle: Long,
        width: Int,
        height: Int,
        strokeSizes: IntArray,
        points: IntArray,
        limit: Int
    ): Array<String>?
}

class HandwritingModel private constructor(handle: Long) : AutoCloseable {
    private val owned = NativeHandle(handle)

    fun recognize(width: Int, height: Int, strokeSizes: IntArray, points: IntArray, limit: Int): List<String>? =
        owned.use {
            if (it == 0L) {
                null
            } else {
                HandwritingNative.nativeRecognize(it, width, height, strokeSizes, points, limit)?.toList()
            }
        }

    override fun close() = owned.release(HandwritingNative::nativeClose)

    companion object {
        fun open(file: File): HandwritingModel? {
            if (!handwritingAvailable) return null
            val handle = HandwritingNative.nativeOpen(file.absolutePath)
            return if (handle == 0L) null else HandwritingModel(handle)
        }
    }
}
