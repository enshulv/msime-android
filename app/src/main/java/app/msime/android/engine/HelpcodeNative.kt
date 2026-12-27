package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object HelpcodeNative {
    @JvmStatic external fun setTable(handle: Long, scheme: Int, path: String): Boolean

    @JvmStatic external fun loadLayout(handle: Long, id: String, text: String): Array<String>

    @JvmStatic external fun layoutTemplate(handle: Long, scheme: Int): String

    @JvmStatic external fun preeditFull(handle: Long): String

    @JvmStatic external fun inputPagedHelpcode(handle: Long, letter: Char, group: Int): Boolean

    @JvmStatic external fun takesSemicolon(handle: Long): Boolean
}

fun MsimeEngine.setQuanpinHelpcode(path: String): Boolean = withHandle {
    EngineWrites.record { "quanpinTable $path" }
    HelpcodeNative.setTable(it, 0, path)
}

fun MsimeEngine.setShuangpinHelpcode(path: String): Boolean = withHandle {
    EngineWrites.record { "shuangpinTable $path" }
    HelpcodeNative.setTable(it, 1, path)
}

fun MsimeEngine.loadShuangpinLayout(id: String, text: String): Array<String> = withHandle {
    EngineWrites.record { "layout $id $text" }
    HelpcodeNative.loadLayout(it, id, text)
}

fun MsimeEngine.shuangpinLayoutTemplate(scheme: Int): String = withHandle { HelpcodeNative.layoutTemplate(it, scheme) }

fun MsimeEngine.inputPagedHelpcode(letter: Char, group: PagingGroup): Boolean =
    withHandle { HelpcodeNative.inputPagedHelpcode(it, letter, group.code) }

fun MsimeEngine.takesSemicolon(): Boolean = withHandle { HelpcodeNative.takesSemicolon(it) }

fun MsimeEngine.preeditFull(): String = withHandle { HelpcodeNative.preeditFull(it) }
