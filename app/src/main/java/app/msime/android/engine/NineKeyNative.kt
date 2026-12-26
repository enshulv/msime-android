package app.msime.android.engine

import app.msime.android.core.MsimeEngine

private object NineKeyNative {
    @JvmStatic external fun choices(handle: Long): Array<String>

    @JvmStatic external fun choose(handle: Long, index: Int): String

    @JvmStatic external fun spelled(handle: Long): String

    @JvmStatic external fun caret(handle: Long): Int

    @JvmStatic external fun moveCaret(handle: Long, position: Int): Boolean

    @JvmStatic external fun deleteNext(handle: Long): Boolean

    @JvmStatic external fun singleCharacters(handle: Long, only: Boolean): Boolean

    @JvmStatic external fun commitAll(handle: Long): String
}

fun MsimeEngine.gridChoices(): List<String> = withHandle { NineKeyNative.choices(it).asList() }

fun MsimeEngine.chooseGridReading(index: Int): String = withHandle { NineKeyNative.choose(it, index) }

fun MsimeEngine.gridSpelling(): String = withHandle { NineKeyNative.spelled(it) }

fun MsimeEngine.gridCaret(): Int = withHandle { NineKeyNative.caret(it) }

fun MsimeEngine.moveGridCaret(position: Int): Boolean = withHandle { NineKeyNative.moveCaret(it, position) }

fun MsimeEngine.deleteAfterGridCaret(): Boolean = withHandle { NineKeyNative.deleteNext(it) }

fun MsimeEngine.showSingleCharacters(only: Boolean): Boolean = withHandle { NineKeyNative.singleCharacters(it, only) }

fun MsimeEngine.commitGridComposition(): String = withHandle { NineKeyNative.commitAll(it) }
