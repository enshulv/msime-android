package app.msime.android.engine

import app.msime.android.core.MsimeEngine

internal fun MsimeEngine.bindHostServices() = withHandle {
    ModesNative.nativeBindLunarCalendar(it)
    ModesNative.nativeBindGlyphFilter(it)
}

fun MsimeEngine.availableModes(): String = withHandle(ModesNative::nativeAvailableModes)

fun MsimeEngine.enterMode(letter: Char): Boolean = withHandle { ModesNative.nativeEnterMode(it, letter) }

fun MsimeEngine.activeMode(): Char? = withHandle(ModesNative::nativeActiveMode).takeIf { it != 0 }?.toChar()

fun MsimeEngine.listingOpen(): Boolean = withHandle(ModesNative::nativeListingOpen)

fun MsimeEngine.closeListing(): Boolean = withHandle(ModesNative::nativeCloseListing)

private object ModesNative {
    @JvmStatic external fun nativeBindGlyphFilter(handle: Long)

    @JvmStatic external fun nativeBindLunarCalendar(handle: Long)

    @JvmStatic external fun nativeAvailableModes(handle: Long): String

    @JvmStatic external fun nativeEnterMode(handle: Long, letter: Char): Boolean

    @JvmStatic external fun nativeActiveMode(handle: Long): Int

    @JvmStatic external fun nativeListingOpen(handle: Long): Boolean

    @JvmStatic external fun nativeCloseListing(handle: Long): Boolean
}
