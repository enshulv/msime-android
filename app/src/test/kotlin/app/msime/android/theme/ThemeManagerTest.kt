package app.msime.android.theme

import app.msime.android.settings.SettingKeys
import app.msime.android.testing.FakeContext
import app.msime.android.testing.assertMatchesGolden
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeManagerTest {
    private val context = FakeContext()
    private val values get() = context.preferences("msime_settings").values

    private fun describe(palette: ThemeManager.Palette) = ThemeManager.Palette::class.java.declaredFields
        .filter { it.type == Int::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers) }
        .sortedBy { it.name }
        .joinToString("") {
            it.isAccessible = true
            "  ${it.name}=${Integer.toHexString(it.getInt(palette))}\n"
        }

    @Test
    fun builtinKeyboardPalettesMatchGolden() {
        val dump = ThemeManager.KEYBOARD_THEME_IDS.drop(1).joinToString("") { id ->
            ThemeManager.setKeyboardTheme(context, id)
            "$id\n" + describe(ThemeManager.keyboardPalette(context))
        }
        assertMatchesGolden("keyboard-palettes", dump)
    }

    @Test
    fun presetsAndIdsMatchGolden() {
        val dump = buildString {
            ThemeManager.PRESET_NAMES.zip(ThemeManager.PRESET_COLORS.toList()).forEach {
                append("${it.first}=${Integer.toHexString(it.second)}\n")
            }
            ThemeManager.KEYBOARD_THEME_IDS.zip(ThemeManager.KEYBOARD_THEME_NAMES).forEach {
                append("${it.first}=${it.second}\n")
            }
            append(Integer.toHexString(ThemeManager.DEFAULT_SEED) + "\n")
            listOf(
                ThemeManager.PREFS, SettingKeys.AndroidThemeAuto.STORAGE, SettingKeys.AndroidThemeSeed.STORAGE,
                SettingKeys.AndroidKeyboardTheme.STORAGE,
                SettingKeys.AndroidKeyBorder.STORAGE,
                SettingKeys.AndroidKeyBorderStroke.STORAGE,
                SettingKeys.AndroidKeyRadius.STORAGE,
                SettingKeys.AndroidKeyHMargin.STORAGE,
                SettingKeys.AndroidKeyVMargin.STORAGE,
                SettingKeys.AndroidKeyboardHeightPercent.STORAGE, ThemeManager.KB_THEME_AUTO
            ).forEach { append("$it\n") }
        }
        assertMatchesGolden("theme-presets", dump)
    }

    @Test
    fun theContractSeedIsThePublishedOne() {
        assertEquals(ThemeManager.DEFAULT_SEED, SettingKeys.AndroidThemeSeed.DEFAULT)
    }
}
