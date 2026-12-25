package app.msime.android.engine

import app.msime.android.core.MsimeEngine

fun MsimeEngine.enter(): String = withHandle(ModesNative::nativeEnter)

fun MsimeEngine.availableModes(): String = withHandle(ModesNative::nativeAvailableModes)

fun MsimeEngine.enterMode(letter: Char): Boolean = withHandle { ModesNative.nativeEnterMode(it, letter) }

fun MsimeEngine.activeMode(): Char? = withHandle(ModesNative::nativeActiveMode).takeIf { it != 0 }?.toChar()

object ModesNative {
    @JvmStatic external fun nativeBindLunarCalendar(handle: Long)

    @JvmStatic external fun nativeEnter(handle: Long): String

    @JvmStatic external fun nativeAvailableModes(handle: Long): String

    @JvmStatic external fun nativeEnterMode(handle: Long, letter: Char): Boolean

    @JvmStatic external fun nativeActiveMode(handle: Long): Int
}
