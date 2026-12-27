package app.msime.android.engine

import app.msime.android.core.MsimeEngine

fun MsimeEngine.loadJapaneseDictionary(path: String): Boolean =
    withHandle { JapaneseNative.nativeLoadDictionary(it, path) }.also { listChanged() }

fun MsimeEngine.japaneseNotice(): String = withHandle(JapaneseNative::nativeNotice)

fun MsimeEngine.candidatePreedit(): String = withHandle(JapaneseNative::nativeCandidatePreedit)

fun MsimeEngine.caret(): Int = withHandle(JapaneseNative::nativeCaret)

fun MsimeEngine.candidateCaret(): Int = withHandle(JapaneseNative::nativeCandidateCaret)

fun MsimeEngine.moveCaret(delta: Int): Boolean = withHandle { JapaneseNative.nativeMoveCaret(it, delta) }

fun MsimeEngine.deleteForward(): String? = withHandle(JapaneseNative::nativeDeleteForward)

fun MsimeEngine.commitJapanese(form: JapaneseForm): String = withHandle { JapaneseNative.nativeCommit(it, form.code) }

fun MsimeEngine.inputKana(key: Char): MsimeEngine.KeyResult =
    withHandle { JapaneseNative.nativeInputKana(it, key.toString()) }
        .let { MsimeEngine.KeyResult(it != null, it.orEmpty()) }

private object JapaneseNative {
    @JvmStatic external fun nativeLoadDictionary(handle: Long, path: String): Boolean

    @JvmStatic external fun nativeNotice(handle: Long): String

    @JvmStatic external fun nativeCandidatePreedit(handle: Long): String

    @JvmStatic external fun nativeCaret(handle: Long): Int

    @JvmStatic external fun nativeCandidateCaret(handle: Long): Int

    @JvmStatic external fun nativeMoveCaret(handle: Long, delta: Int): Boolean

    @JvmStatic external fun nativeDeleteForward(handle: Long): String?

    @JvmStatic external fun nativeInputKana(handle: Long, kana: String): String?

    @JvmStatic external fun nativeCommit(handle: Long, form: Int): String
}
