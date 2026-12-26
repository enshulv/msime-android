package app.msime.android.engine

fun checkShuangpinLayoutText(id: String, text: String): String = SchemeFileNative.checkLayout(id, text)

fun builtinShuangpinLayoutText(scheme: Int): String = SchemeFileNative.builtinLayout(scheme)

fun encodeShuangpinReadings(id: String, layout: String, contexts: String): String =
    SchemeFileNative.encodeReadings(id, layout, contexts)

private object SchemeFileNative {
    init {
        System.loadLibrary("msime")
    }

    @JvmStatic external fun checkLayout(id: String, text: String): String

    @JvmStatic external fun builtinLayout(scheme: Int): String

    @JvmStatic external fun encodeReadings(id: String, text: String, readings: String): String
}
