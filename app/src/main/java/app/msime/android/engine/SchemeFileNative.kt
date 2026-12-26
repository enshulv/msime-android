package app.msime.android.engine

fun checkShuangpinLayoutText(id: String, text: String): String = SchemeFileNative.checkLayout(id, text)

fun builtinShuangpinLayoutText(scheme: Int): String = SchemeFileNative.builtinLayout(scheme)

private object SchemeFileNative {
    init {
        System.loadLibrary("msime")
    }

    @JvmStatic external fun checkLayout(id: String, text: String): String

    @JvmStatic external fun builtinLayout(scheme: Int): String
}
