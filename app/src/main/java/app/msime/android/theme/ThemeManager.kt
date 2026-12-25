/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Theme tokens and keyboard theme presets are adapted from
 * fcitx5-android data/theme/Theme.kt, ThemePreset.kt and ThemePrefs.kt.
 */
package app.msime.android.theme

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeTonalSpot

object ThemeManager {
    const val PREFS = SettingsStore.PREFS

    const val KB_THEME_AUTO = "auto"

    const val DEFAULT_SEED: Int = SettingKeys.AndroidThemeSeed.DEFAULT

    @JvmField
    val PRESET_NAMES = arrayOf("水杉绿", "靛蓝", "紫藤", "樱花", "琥珀", "青碧", "石墨", "玫红")

    @JvmField
    val PRESET_COLORS = intArrayOf(
        0xFF2E6B4F.toInt(),
        0xFF1A73E8.toInt(),
        0xFF6750A4.toInt(),
        0xFFC2185B.toInt(),
        0xFFB26A00.toInt(),
        0xFF00796B.toInt(),
        0xFF5F6368.toInt(),
        0xFFAD1457.toInt()
    )

    @JvmField
    val KEYBOARD_THEME_IDS = arrayOf(
        KB_THEME_AUTO,
        "material_light",
        "material_dark",
        "pixel_light",
        "pixel_dark",
        "nord_dark",
        "amoled_black",
        "transparent_dark"
    )

    @JvmField
    val KEYBOARD_THEME_NAMES = arrayOf(
        "跟随应用（Material You）",
        "Material Light",
        "Material Dark",
        "Pixel Light",
        "Pixel Dark",
        "Nord Dark",
        "AMOLED 黑",
        "透明深色"
    )

    fun prefs(context: Context): SharedPreferences = SettingsStore(context).raw()

    fun isAuto(context: Context): Boolean =
        prefs(context).getBoolean(SettingKeys.AndroidThemeAuto.STORAGE, SettingKeys.AndroidThemeAuto.DEFAULT)

    fun setAuto(context: Context, auto: Boolean) {
        prefs(context).edit().putBoolean(SettingKeys.AndroidThemeAuto.STORAGE, auto).apply()
    }

    fun manualSeed(context: Context): Int = prefs(context).getInt(SettingKeys.AndroidThemeSeed.STORAGE, DEFAULT_SEED)

    fun setManualSeed(context: Context, color: Int) {
        prefs(context).edit().putInt(SettingKeys.AndroidThemeSeed.STORAGE, color).apply()
    }

    fun themeMode(context: Context): String = SettingKeys.AppearanceThemeMode.read(
        prefs(context).getString(SettingKeys.AppearanceThemeMode.STORAGE, null)
    )

    fun isDark(context: Context): Boolean = ThemeMode.isDark(
        themeMode(context),
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    )

    private fun nightModeOfSettingsPages(context: Context): Int {
        val settingsTheme = SettingKeys.AppearanceThemeSettings.read(
            prefs(context).getString(SettingKeys.AppearanceThemeSettings.STORAGE, null)
        )
        return when (ThemeMode.ofSettingsPages(settingsTheme, themeMode(context))) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    }

    fun seed(context: Context): Int {
        if (!isAuto(context)) return manualSeed(context)
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                return context.getColor(android.R.color.system_accent1_500)
            } catch (ignored: Exception) {
            }
        }
        return DEFAULT_SEED
    }

    fun scheme(context: Context): DynamicScheme = SchemeTonalSpot(Hct.fromInt(seed(context)), isDark(context), 0.0)

    fun keyboardTheme(context: Context): String =
        prefs(context).getString(SettingKeys.AndroidKeyboardTheme.STORAGE, SettingKeys.AndroidKeyboardTheme.DEFAULT)
            ?: SettingKeys.AndroidKeyboardTheme.DEFAULT

    fun setKeyboardTheme(context: Context, id: String) {
        prefs(context).edit().putString(SettingKeys.AndroidKeyboardTheme.STORAGE, id).apply()
    }

    fun keyboardThemeIndex(context: Context): Int {
        val id = keyboardTheme(context)
        for (i in KEYBOARD_THEME_IDS.indices) {
            if (KEYBOARD_THEME_IDS[i] == id) return i
        }
        return 0
    }

    fun keyBorder(context: Context): Boolean =
        prefs(context).getBoolean(SettingKeys.AndroidKeyBorder.STORAGE, SettingKeys.AndroidKeyBorder.DEFAULT)

    fun setKeyBorder(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(SettingKeys.AndroidKeyBorder.STORAGE, value).apply()
    }

    fun keyBorderStroke(context: Context): Boolean = prefs(
        context
    ).getBoolean(SettingKeys.AndroidKeyBorderStroke.STORAGE, SettingKeys.AndroidKeyBorderStroke.DEFAULT)

    fun setKeyBorderStroke(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(SettingKeys.AndroidKeyBorderStroke.STORAGE, value).apply()
    }

    fun keyRadiusDp(context: Context): Int =
        prefs(context).getInt(SettingKeys.AndroidKeyRadius.STORAGE, SettingKeys.AndroidKeyRadius.DEFAULT)

    fun setKeyRadiusDp(context: Context, value: Int) {
        prefs(
            context
        ).edit().putInt(
            SettingKeys.AndroidKeyRadius.STORAGE,
            value.coerceIn(SettingKeys.AndroidKeyRadius.MIN, SettingKeys.AndroidKeyRadius.MAX)
        ).apply()
    }

    fun keyHMarginDp(context: Context): Int =
        prefs(context).getInt(SettingKeys.AndroidKeyHMargin.STORAGE, SettingKeys.AndroidKeyHMargin.DEFAULT)

    fun setKeyHMarginDp(context: Context, value: Int) {
        prefs(
            context
        ).edit().putInt(
            SettingKeys.AndroidKeyHMargin.STORAGE,
            value.coerceIn(SettingKeys.AndroidKeyHMargin.MIN, SettingKeys.AndroidKeyHMargin.MAX)
        ).apply()
    }

    fun keyVMarginDp(context: Context): Int =
        prefs(context).getInt(SettingKeys.AndroidKeyVMargin.STORAGE, SettingKeys.AndroidKeyVMargin.DEFAULT)

    fun setKeyVMarginDp(context: Context, value: Int) {
        prefs(
            context
        ).edit().putInt(
            SettingKeys.AndroidKeyVMargin.STORAGE,
            value.coerceIn(SettingKeys.AndroidKeyVMargin.MIN, SettingKeys.AndroidKeyVMargin.MAX)
        ).apply()
    }

    fun keyboardHeightPercent(context: Context): Int = prefs(
        context
    ).getInt(SettingKeys.AndroidKeyboardHeightPercent.STORAGE, SettingKeys.AndroidKeyboardHeightPercent.DEFAULT)

    fun setKeyboardHeightPercent(context: Context, value: Int) {
        prefs(
            context
        ).edit().putInt(
            SettingKeys.AndroidKeyboardHeightPercent.STORAGE,
            value.coerceIn(SettingKeys.AndroidKeyboardHeightPercent.MIN, SettingKeys.AndroidKeyboardHeightPercent.MAX)
        ).apply()
    }

    class Palette {
        @JvmField var backgroundColor = 0

        @JvmField var barColor = 0

        @JvmField var keyboardColor = 0

        @JvmField var keyBackground = 0

        @JvmField var keyText = 0

        @JvmField var candidateText = 0

        @JvmField var candidateLabel = 0

        @JvmField var candidateComment = 0

        @JvmField var altKeyBackground = 0

        @JvmField var altKeyText = 0

        @JvmField var accentKeyBackground = 0

        @JvmField var accentKeyText = 0

        @JvmField var keyPressHighlight = 0

        @JvmField var keyShadow = 0

        @JvmField var popupBackground = 0

        @JvmField var popupText = 0

        @JvmField var spaceBar = 0

        @JvmField var divider = 0

        @JvmField var clipboardEntry = 0

        @JvmField var activeBackground = 0

        @JvmField var activeForeground = 0

        @JvmField var keyBorderColor = 0

        @JvmField var panelBg = 0

        @JvmField var key = 0

        @JvmField var keyPressed = 0

        @JvmField var fn = 0

        @JvmField var fnPressed = 0

        @JvmField var text = 0

        @JvmField var hint = 0

        @JvmField var icon = 0

        @JvmField var surface = 0

        @JvmField var surfaceContainerLow = 0

        @JvmField var surfaceContainer = 0

        @JvmField var onSurface = 0

        @JvmField var onSurfaceVariant = 0

        @JvmField var primary = 0

        @JvmField var primaryContainer = 0

        @JvmField var onPrimaryContainer = 0

        @JvmField var secondaryContainer = 0

        @JvmField var onSecondaryContainer = 0

        @JvmField var outline = 0

        @JvmField var outlineVariant = 0
    }

    @Suppress("RestrictedApi")
    fun palette(context: Context): Palette {
        val s = scheme(context)
        val m = MaterialDynamicColors()
        val pal = Palette()
        pal.surface = m.surface().getArgb(s)
        pal.surfaceContainerLow = m.surfaceContainerLow().getArgb(s)
        pal.surfaceContainer = m.surfaceContainer().getArgb(s)
        pal.onSurface = m.onSurface().getArgb(s)
        pal.onSurfaceVariant = m.onSurfaceVariant().getArgb(s)
        pal.primary = m.primary().getArgb(s)
        pal.primaryContainer = m.primaryContainer().getArgb(s)
        pal.onPrimaryContainer = m.onPrimaryContainer().getArgb(s)
        pal.secondaryContainer = m.secondaryContainer().getArgb(s)
        pal.onSecondaryContainer = m.onSecondaryContainer().getArgb(s)
        pal.outline = m.outline().getArgb(s)
        pal.outlineVariant = m.outlineVariant().getArgb(s)
        return pal
    }

    fun keyboardPalette(context: Context): Palette {
        val id = keyboardTheme(context)
        if (KB_THEME_AUTO != id) {
            val builtin = builtin(id)
            if (builtin != null) return builtin
        }
        return materialYouPalette(context)
    }

    @Suppress("RestrictedApi")
    private fun materialYouPalette(context: Context): Palette {
        val s = scheme(context)
        val m = MaterialDynamicColors()
        val dark = isDark(context)
        val n = s.neutralPalette
        val nv = s.neutralVariantPalette
        val p = s.primaryPalette
        val pal = Palette()
        pal.backgroundColor = n.tone(if (dark) 12 else 93)
        pal.barColor = n.tone(if (dark) 12 else 93)
        pal.keyboardColor = n.tone(if (dark) 12 else 93)
        pal.keyBackground = if (dark) n.tone(17) else n.tone(100)
        pal.keyText = if (dark) n.tone(90) else n.tone(10)
        pal.candidateText = if (dark) n.tone(90) else n.tone(10)
        pal.candidateLabel = if (dark) n.tone(80) else n.tone(30)
        pal.candidateComment = if (dark) nv.tone(80) else nv.tone(30)
        pal.altKeyBackground = if (dark) p.tone(25) else p.tone(90)
        pal.altKeyText = if (dark) n.tone(90) else n.tone(10)
        pal.accentKeyBackground = if (dark) p.tone(30) else p.tone(90)
        pal.accentKeyText = if (dark) n.tone(90) else n.tone(10)
        pal.keyPressHighlight = if (dark) 0x33FFFFFF else 0x1F000000
        pal.keyShadow = 0x00000000
        pal.popupBackground = if (dark) n.tone(22) else n.tone(98)
        pal.popupText = if (dark) n.tone(90) else n.tone(10)
        pal.spaceBar = if (dark) n.tone(17) else n.tone(100)
        pal.divider = if (dark) nv.tone(30) else nv.tone(80)
        pal.clipboardEntry = if (dark) n.tone(17) else n.tone(100)
        pal.activeBackground = m.primary().getArgb(s)
        pal.activeForeground = m.onPrimary().getArgb(s)
        pal.keyBorderColor = pal.divider

        pal.panelBg = pal.keyboardColor
        pal.key = pal.keyBackground
        pal.keyPressed = if (dark) p.tone(30) else p.tone(90)
        pal.fn = pal.altKeyBackground
        pal.fnPressed = if (dark) p.tone(35) else p.tone(80)
        pal.text = pal.keyText
        pal.hint = pal.candidateComment
        pal.icon = pal.keyText
        return pal
    }

    private fun builtin(id: String): Palette? = when (id) {
        "material_light" -> palette(
            longArrayOf(
                0xffeceff1, 0xffe4e7e9, 0xffeceff1, 0xfffbfbfc, 0xff37474f,
                0xff37474f, 0xff7a858a, 0xffdfe2e4, 0xff7a858a,
                0xff5cb5ab, 0xffffffff, 0x1f000000, 0xffc0c3c4,
                0xffd9dbdd, 0xff37474f, 0xffc9ced1, 0x1f000000,
                0xfffbfbfc, 0xff80cbc4, 0xff37474f
            )
        )

        "material_dark" -> palette(
            longArrayOf(
                0xff263238, 0xff21272b, 0xff263238, 0xff404a50, 0xffd9dbdc,
                0xffd9dbdc, 0xffadb1b3, 0xff313c42, 0xffadb1b3,
                0xff6eaca8, 0xffffffff, 0x33ffffff, 0xff1f292e,
                0xff3c474c, 0xffffffff, 0xff3b464c, 0x1fffffff,
                0xff404a50, 0xff4db6ac, 0xffffffff
            )
        )

        "pixel_light" -> palette(
            longArrayOf(
                0xffeeeeee, 0xffeeeeee, 0xfffafafa, 0xffffffff, 0xff212121,
                0xff212121, 0xff6e6e6e, 0xffe1e1e1, 0xff6e6e6e,
                0xff4285f4, 0xffffffff, 0x1f000000, 0xffc2c2c2,
                0xffeeeeee, 0xff212121, 0xffdbdbdb, 0x1f000000,
                0xffffffff, 0xff5e97f6, 0xffffffff
            )
        )

        "pixel_dark" -> palette(
            longArrayOf(
                0xff2d2d2d, 0xff373737, 0xff2d2d2d, 0xff464646, 0xfffafafa,
                0xfffafafa, 0xffacacac, 0xff373737, 0xffacacac,
                0xff5e97f6, 0xffffffff, 0x33ffffff, 0xff252525,
                0xff373737, 0xfffafafa, 0xff4a4a4a, 0x1fffffff,
                0xff464646, 0xff5e97f6, 0xfffafafa
            )
        )

        "nord_dark" -> palette(
            longArrayOf(
                0xff2E3440, 0xff434C5E, 0xff2E3440, 0xff4C566A, 0xffECEFF4,
                0xffECEFF4, 0xffD8DEE9, 0xff3B4252, 0xffD8DEE9,
                0xff88C0D0, 0xff2E3440, 0x33ffffff, 0xff434C5E,
                0xff434C5E, 0xffECEFF4, 0xff4C566A, 0x1fffffff,
                0xff4C566A, 0xff88C0D0, 0xff2E3440
            )
        )

        "amoled_black" -> palette(
            longArrayOf(
                0xff000000, 0xff373737, 0xff000000, 0xff2e2e2e, 0xffffffff,
                0xffffffff, 0xffa1a1a1, 0xff141414, 0xffa1a1a1,
                0xff80cbc4, 0xffffffff, 0x33ffffff, 0xff000000,
                0xff373737, 0xffffffff, 0xff727272, 0x1fffffff,
                0xff2e2e2e, 0xff26a69a, 0xffffffff
            )
        )

        "transparent_dark" -> palette(
            longArrayOf(
                0xff2d2d2d, 0x4c000000, 0x00000000, 0x4bffffff, 0xffffffff,
                0xffffffff, 0xc9ffffff, 0x0cffffff, 0xc9ffffff,
                0xff5e97f6, 0xffffffff, 0x1f000000, 0x00000000,
                0xff373737, 0xfffafafa, 0x4bffffff, 0x1fffffff,
                0x32ffffff, 0xff5e97f6, 0xfffafafa
            )
        )

        else -> null
    }

    private fun palette(argb: LongArray): Palette {
        val colors = argb.map { it.toInt() }.iterator()
        val p = Palette()
        p.backgroundColor = colors.next()
        p.barColor = colors.next()
        p.keyboardColor = colors.next()
        p.keyBackground = colors.next()
        p.keyText = colors.next()
        p.candidateText = colors.next()
        p.candidateComment = colors.next()
        p.altKeyBackground = colors.next()
        p.altKeyText = colors.next()
        p.accentKeyBackground = colors.next()
        p.accentKeyText = colors.next()
        p.keyPressHighlight = colors.next()
        p.keyShadow = colors.next()
        p.popupBackground = colors.next()
        p.popupText = colors.next()
        p.spaceBar = colors.next()
        p.divider = colors.next()
        p.clipboardEntry = colors.next()
        p.activeBackground = colors.next()
        p.activeForeground = colors.next()
        p.candidateLabel = p.candidateText
        p.keyBorderColor = p.divider

        p.panelBg = p.keyboardColor
        p.key = p.keyBackground
        p.keyPressed = p.altKeyBackground
        p.fn = p.altKeyBackground
        p.fnPressed = p.accentKeyBackground
        p.text = p.keyText
        p.hint = p.candidateComment
        p.icon = p.keyText
        return p
    }

    fun activityStyle(context: Context): String = "${nightModeOfSettingsPages(context)} ${seed(context)}"

    fun applyToActivity(activity: Activity) {
        (activity as? AppCompatActivity)?.delegate?.localNightMode = nightModeOfSettingsPages(activity)
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                val options = DynamicColorsOptions.Builder()
                    .setContentBasedSource(seed(activity))
                    .build()
                DynamicColors.applyToActivityIfAvailable(activity, options)
            } catch (ignored: Throwable) {
            }
        }
    }
}
