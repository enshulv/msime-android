package app.msime.android.engine

import java.io.File

class HandwritingModel private constructor(private var handle: Long) : AutoCloseable {
    @Synchronized
    fun recognize(width: Int, height: Int, strokeSizes: IntArray, points: IntArray, limit: Int): List<String>? =
        if (handle == 0L) {
            null
        } else {
            HandwritingNative.nativeRecognize(handle, width, height, strokeSizes, points, limit)?.toList()
        }

    @Synchronized
    override fun close() {
        if (handle != 0L) HandwritingNative.nativeClose(handle)
        handle = 0L
    }

    companion object {
        val available: Boolean by lazy {
            try {
                System.loadLibrary("msime")
                true
            } catch (e: UnsatisfiedLinkError) {
                false
            }
        }

        fun open(file: File): HandwritingModel? {
            if (!available) return null
            val handle = HandwritingNative.nativeOpen(file.absolutePath)
            return if (handle == 0L) null else HandwritingModel(handle)
        }
    }
}
