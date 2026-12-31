package app.msime.android.theme

import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.testing.FakeContext
import app.msime.android.testing.assertMatchesGolden
import java.io.File
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ThemeManagerTest {
    private val context = FakeContext()
    private val values get() = context.preferences("msime_settings").values

    private fun presetNames(): List<String> {
        val strings = File("src/main/res/values/page_strings.xml").readText()
        val array = strings.substringAfter("name=\"theme_preset_names\">").substringBefore("</string-array>")
        return Regex("<item>(.*)</item>").findAll(array).map { it.groupValues[1] }.toList()
    }

    private fun describe(palette: ThemeManager.Palette) = ThemeManager.Palette::class.java.declaredFields
        .filter { it.type == Int::class.javaPrimitiveType && !Modifier.isStatic(it.modifiers) }
        .sortedBy { it.name }
        .joinToString("") {
            it.isAccessible = true
            "  ${it.name}=${Integer.toHexString(it.getInt(palette))}\n"
        }

    @Test
    fun builtinKeyboardPalettesMatchGolden() {
        val application = RuntimeEnvironment.getApplication()
        val dump = ThemeManager.KEYBOARD_THEME_IDS.drop(1).joinToString("") { id ->
            ThemeManager.setKeyboardTheme(application, id)
            "$id\n" + describe(ThemeManager.keyboardPalette(application))
        }
        assertMatchesGolden("keyboard-palettes", dump)
    }

    @Test
    fun presetsAndIdsMatchGolden() {
        val dump = buildString {
            presetNames().zip(ThemeManager.PRESET_COLORS.toList()).forEach {
                append("${it.first}=${Integer.toHexString(it.second)}\n")
            }
            ThemeManager.KEYBOARD_THEME_IDS.zip(themeNames()).forEach {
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
    fun defaults() {
        assertEquals(true, ThemeManager.isAuto(context))
        assertEquals(0xFF2E6B4F.toInt(), ThemeManager.manualSeed(context))
        assertEquals("auto", ThemeManager.keyboardTheme(context))
        assertEquals(0, ThemeManager.keyboardThemeIndex(context))
        assertEquals(true, ThemeManager.keyBorder(context))
        assertEquals(false, ThemeManager.keyBorderStroke(context))
        assertEquals(6, ThemeManager.keyRadiusDp(context))
        assertEquals(0, ThemeManager.keyHMarginDp(context))
        assertEquals(0, ThemeManager.keyVMarginDp(context))
        assertEquals(0, ThemeManager.keyboardHeightPercent(context))
        assertTrue(values.isEmpty())
    }

    @Test
    fun settersClampBeforeStoring() {
        fun stored(write: (Int) -> Unit, key: String, vararg inputs: Int) = inputs.map {
            write(it)
            values[key]
        }
        assertEquals(
            listOf<Any?>(0, 24, 7),
            stored({ ThemeManager.setKeyRadiusDp(context, it) }, "android.key_radius", -1, 25, 7)
        )
        assertEquals(
            listOf<Any?>(-2, 12),
            stored({ ThemeManager.setKeyHMarginDp(context, it) }, "key_h_margin", -3, 13)
        )
        assertEquals(
            listOf<Any?>(-3, 12),
            stored({ ThemeManager.setKeyVMarginDp(context, it) }, "key_v_margin", -4, 13)
        )
        assertEquals(
            listOf<Any?>(0, 60),
            stored({ ThemeManager.setKeyboardHeightPercent(context, it) }, "keyboard_height_percent", -1, 61)
        )
    }

    @Test
    fun unclampedReadsAndWrites() {
        ThemeManager.setAuto(context, false)
        ThemeManager.setManualSeed(context, 5)
        ThemeManager.setKeyBorder(context, true)
        ThemeManager.setKeyBorderStroke(context, true)
        ThemeManager.setKeyboardTheme(context, "nord_dark")
        assertEquals(
            mapOf<String, Any>(
                "theme_auto" to false,
                "theme_seed" to 5,
                "android.key_border" to true,
                "key_border_stroke" to true,
                "keyboard_theme" to "nord_dark"
            ),
            values
        )
        assertEquals(5, ThemeManager.seed(context))
        assertEquals(5, ThemeManager.keyboardThemeIndex(context))
        values["keyboard_theme"] = "unknown"
        assertEquals(0, ThemeManager.keyboardThemeIndex(context))
        values["android.key_radius"] = 99
        assertEquals(99, ThemeManager.keyRadiusDp(context))
    }

    @Test
    fun theContractSeedIsThePublishedOne() {
        assertEquals(ThemeManager.DEFAULT_SEED, SettingKeys.AndroidThemeSeed.DEFAULT)
    }

    private fun themeNames(): List<String> {
        val entry = SettingCatalog.entries.first { it.key == SettingKeys.AndroidKeyboardTheme.KEY }
        return (entry.control as SettingControl.Choice).labels
    }
}
