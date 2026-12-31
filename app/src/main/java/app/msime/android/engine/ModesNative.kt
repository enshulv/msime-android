package app.msime.android.engine

import app.msime.android.core.MsimeEngine

internal fun MsimeEngine.bindHostServices() = withHandle {
    ModesNative.nativeBindLunarCalendar(it)
    ModesNative.nativeBindGlyphFilter(it)
}

fun MsimeEngine.availableModes(): String = withHandle(ModesNative::nativeAvailableModes)

fun MsimeEngine.enterMode(letter: Char): Boolean = withHandle { ModesNative.nativeEnterMode(it, letter) }

fun MsimeEngine.activeMode(): Char? = withHandle(ModesNative::nativeActiveMode).takeIf { it != 0 }?.toChar()

data class PanelFind(val text: String, val name: String = "", val akin: Boolean = false)

fun MsimeEngine.panelSearch(group: Char, code: String, limit: Int): List<PanelFind> =
    withHandle { ModesNative.nativePanelSearch(it, group, code, limit) }.asList().chunked(3) { (text, name, akin) ->
        PanelFind(text, name, akin.isNotEmpty())
    }

fun MsimeEngine.listingOpen(): Boolean = withHandle(ModesNative::nativeListingOpen)

fun MsimeEngine.closeListing(): Boolean = withHandle(ModesNative::nativeCloseListing)

private object ModesNative {
    @JvmStatic external fun nativeBindGlyphFilter(handle: Long)

    @JvmStatic external fun nativeBindLunarCalendar(handle: Long)

    @JvmStatic external fun nativeAvailableModes(handle: Long): String

    @JvmStatic external fun nativePanelSearch(handle: Long, group: Char, code: String, limit: Int): Array<String>

    @JvmStatic external fun nativeEnterMode(handle: Long, letter: Char): Boolean

    @JvmStatic external fun nativeActiveMode(handle: Long): Int

    @JvmStatic external fun nativeListingOpen(handle: Long): Boolean

    @JvmStatic external fun nativeCloseListing(handle: Long): Boolean
}
