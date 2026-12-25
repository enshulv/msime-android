package app.msime.android.engine

object HandwritingNative {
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
