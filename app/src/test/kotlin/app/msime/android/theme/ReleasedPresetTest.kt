package app.msime.android.theme

import android.content.Context
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ReleasedPresetTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun paletteOf(id: String): ThemeManager.Palette {
        SettingsStore(context).raw().edit().putString(SettingKeys.AndroidKeyboardTheme.STORAGE, id).commit()
        return ThemeManager.keyboardPalette(context)
    }

    private fun rgb(value: Long) = (0xFF000000 or value).toInt()

    @Test
    fun theFivePresetsOfTheReleasedAppKeepTheirColours() {
        val expected = mapOf(
            "shuishan" to listOf(0x1E1F1CL, 0x2F302CL, 0x23241FL, 0xFFFFFFL, 0x9FB5A3L, 0x7FE08EL),
            "light" to listOf(0xE4E6EAL, 0xFFFFFFL, 0xC8CCD3L, 0x1A1A1AL, 0x6A6F76L, 0x005FB8L),
            "paper" to listOf(0xE6E1D5L, 0xFBF9F4L, 0xD3CCBCL, 0x1A1E1BL, 0x6E6A5EL, 0x2C7A4BL),
            "night" to listOf(0x0F1B22L, 0x1D3340L, 0x15252EL, 0xE6F1F4L, 0x86A6B0L, 0x4FD1C5L),
            "ink" to listOf(0x111111L, 0x2A2A2AL, 0x1C1C1CL, 0xF2F2F2L, 0x9A9A9AL, 0xFFFFFFL)
        )
        for ((id, colours) in expected) {
            assertTrue(id, id in ThemeManager.KEYBOARD_THEME_IDS)
            val palette = paletteOf(id)

            assertEquals(
                id,
                colours.map(::rgb),
                with(palette) { listOf(panelBg, key, fn, text, hint, activeBackground) }
            )
            assertEquals(id, rgb(colours[4]), palette.icon)
            assertEquals(id, palette.panelBg, palette.barColor)
        }
    }

    @Test
    fun lightAndDarkPresetsShareTheirOwnConfirmKeyAndDivider() {
        for (id in listOf("light", "paper")) {
            val palette = paletteOf(id)

            assertEquals(
                id,
                listOf(rgb(0x2C7A4B), rgb(0xFFFFFF), 0x1F000000),
                with(palette) {
                    listOf(accentKeyBackground, accentKeyText, divider)
                }
            )
        }
        for (id in listOf("shuishan", "night", "ink")) {
            val palette = paletteOf(id)

            assertEquals(
                id,
                listOf(rgb(0x8FD5A6), rgb(0x003920), 0x24FFFFFF),
                with(palette) {
                    listOf(accentKeyBackground, accentKeyText, divider)
                }
            )
        }
    }

    @Test
    fun textOnASelectedKeyIsReadable() {
        assertEquals(rgb(0xFFFFFF), paletteOf("light").activeForeground)
        for (id in listOf("shuishan", "night", "ink")) {
            assertEquals(id, rgb(0x000000), paletteOf(id).activeForeground)
        }
    }
}
