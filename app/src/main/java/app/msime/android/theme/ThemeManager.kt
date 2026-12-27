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
import android.graphics.Typeface
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose
import app.msime.android.settings.read
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeTonalSpot

object ThemeManager {
    const val PREFS = SettingsStore.PREFS

    const val KB_THEME_AUTO = "auto"

    private val RELEASED_THEME_IDS = setOf("shuishan", "light", "paper", "night", "ink")

    private const val TOOLBAR_ACTIVE_ALPHA = 0x24

    const val DEFAULT_SEED: Int = SettingKeys.AndroidThemeSeed.DEFAULT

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
        "transparent_dark",
        "xuanzhi_light",
        "yangliu_light",
        "qiugui_light",
        "dailan_dark",
        "shuishan",
        "light",
        "paper",
        "night",
        "ink"
    )

    fun prefs(context: Context): SharedPreferences = SettingsStore(context).raw()

    fun isAuto(context: Context): Boolean = prefs(context).read(SettingKeys.AndroidThemeAuto)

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
        ((context.resources?.configuration?.uiMode ?: 0) and Configuration.UI_MODE_NIGHT_MASK) ==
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
        if (Build.VERSION.SDK_INT >= 31 && DynamicColors.isDynamicColorAvailable()) {
            try {
                return context.getColor(android.R.color.system_accent1_500)
            } catch (ignored: Exception) {
            }
        }
        return DEFAULT_SEED
    }

    fun scheme(context: Context): DynamicScheme = SchemeTonalSpot(Hct.fromInt(seed(context)), isDark(context), 0.0)

    fun keyboardTheme(context: Context): String = prefs(context).choose(SettingKeys.AndroidKeyboardTheme)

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

    fun keyBorder(context: Context): Boolean = prefs(context).read(SettingKeys.AndroidKeyBorder)

    fun setKeyBorder(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(SettingKeys.AndroidKeyBorder.STORAGE, value).apply()
    }

    fun keyBorderStroke(context: Context): Boolean = prefs(
        context
    ).read(SettingKeys.AndroidKeyBorderStroke)

    fun setKeyBorderStroke(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(SettingKeys.AndroidKeyBorderStroke.STORAGE, value).apply()
    }

    fun keyRadiusDp(context: Context): Int = prefs(context).read(SettingKeys.AndroidKeyRadius)

    fun setKeyRadiusDp(context: Context, value: Int) {
        prefs(
            context
        ).edit().putInt(
            SettingKeys.AndroidKeyRadius.STORAGE,
            value.coerceIn(SettingKeys.AndroidKeyRadius.MIN, SettingKeys.AndroidKeyRadius.MAX)
        ).apply()
    }

    fun keyHMarginDp(context: Context): Int = prefs(context).read(SettingKeys.AndroidKeyHMargin)

    fun setKeyHMarginDp(context: Context, value: Int) {
        prefs(
            context
        ).edit().putInt(
            SettingKeys.AndroidKeyHMargin.STORAGE,
            value.coerceIn(SettingKeys.AndroidKeyHMargin.MIN, SettingKeys.AndroidKeyHMargin.MAX)
        ).apply()
    }

    fun keyVMarginDp(context: Context): Int = prefs(context).read(SettingKeys.AndroidKeyVMargin)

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
    ).read(SettingKeys.AndroidKeyboardHeightPercent)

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

    private fun look(context: Context): Look = SkinChoice.of(context).chosen(isDark(context))

    fun keyboardSkin(context: Context): SkinDesign? = (look(context) as? Look.Design)?.design

    fun keyboardPalette(context: Context): Palette {
        val id = when (val look = look(context)) {
            is Look.Design -> return SkinPalette.of(look.design)
            is Look.Theme -> look.id
        }
        if (KB_THEME_AUTO != id) {
            val builtin = builtin(id)
            if (builtin != null) return builtin
        }
        return materialYouPalette(context)
    }

    fun selectedTab(context: Context): Pair<Int, Int>? = keyboardSkin(context)?.let(SkinPalette::selectedTab)

    fun releasedBackground(context: Context): Int? {
        val theme = look(context) as? Look.Theme ?: return null
        return builtin(theme.id)?.takeIf { theme.id in RELEASED_THEME_IDS }?.keyboardColor
    }

    fun toolbarActiveColor(context: Context): Int {
        val design = keyboardSkin(context) ?: return keyboardPalette(context).keyPressHighlight
        return (TOOLBAR_ACTIVE_ALPHA shl 24) or (design.accent and 0xFFFFFF)
    }

    fun keyboardTypeface(context: Context, medium: Boolean): Typeface = when {
        keyboardSkin(context)?.monospaced == true ->
            Typeface.create(Typeface.MONOSPACE, if (medium) Typeface.BOLD else Typeface.NORMAL)

        medium -> Fonts.medium(context)

        else -> Fonts.regular(context)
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

    internal fun builtin(id: String): Palette? = when (id) {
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

        "xuanzhi_light" -> palette(
            longArrayOf(
                0xfff3eee2, 0xffece5d6, 0xfff3eee2, 0xfffcf9f1, 0xff2b2b2b,
                0xff2b2b2b, 0xff645d50, 0xffe3dac6, 0xff463f33,
                0xff9e2b25, 0xfffff8ee, 0x1f000000, 0xffcabfa6,
                0xfffcf9f1, 0xff2b2b2b, 0xfffcf9f1, 0xffd8cfbb,
                0xfffcf9f1, 0xff9e2b25, 0xfffff8ee
            )
        )

        "yangliu_light" -> palette(
            longArrayOf(
                0xffe6efe2, 0xffdce8d7, 0xffe6efe2, 0xfff9fcf6, 0xff1f3324,
                0xff1f3324, 0xff476049, 0xffcfdfc8, 0xff2e4a34,
                0xff356d43, 0xffffffff, 0x1f000000, 0xffb7c9b0,
                0xfff9fcf6, 0xff1f3324, 0xfff9fcf6, 0xffc3d5bd,
                0xfff9fcf6, 0xff356d43, 0xffffffff
            )
        )

        "qiugui_light" -> palette(
            longArrayOf(
                0xfff6eddc, 0xffefe3cb, 0xfff6eddc, 0xfffffaf0, 0xff3a2c14,
                0xff3a2c14, 0xff6e5a34, 0xffead9b4, 0xff4f3d17,
                0xff805300, 0xffffffff, 0x1f000000, 0xffd2bf96,
                0xfffffaf0, 0xff3a2c14, 0xfffffaf0, 0xffddcca6,
                0xfffffaf0, 0xff805300, 0xffffffff
            )
        )

        "dailan_dark" -> palette(
            longArrayOf(
                0xff1f2a3a, 0xff27344a, 0xff1f2a3a, 0xff33425c, 0xffeef1f6,
                0xffeef1f6, 0xffb4bfd2, 0xff29364c, 0xffcdd6e6,
                0xffd9b45b, 0xff1f2a3a, 0x33ffffff, 0xff141c28,
                0xff3a4a66, 0xffeef1f6, 0xff33425c, 0xff3d4c66,
                0xff33425c, 0xffd9b45b, 0xff1f2a3a
            )
        )

        "shuishan" -> released(0xff1E1F1C, 0xff2F302C, 0xff23241F, 0xffFFFFFF, 0xff9FB5A3, 0xff7FE08E, dark = true)

        "light" -> released(0xffE4E6EA, 0xffFFFFFF, 0xffC8CCD3, 0xff1A1A1A, 0xff6A6F76, 0xff005FB8, dark = false)

        "paper" -> released(0xffE6E1D5, 0xffFBF9F4, 0xffD3CCBC, 0xff1A1E1B, 0xff6E6A5E, 0xff2C7A4B, dark = false)

        "night" -> released(0xff0F1B22, 0xff1D3340, 0xff15252E, 0xffE6F1F4, 0xff86A6B0, 0xff4FD1C5, dark = true)

        "ink" -> released(0xff111111, 0xff2A2A2A, 0xff1C1C1C, 0xffF2F2F2, 0xff9A9A9A, 0xffFFFFFF, dark = true)

        else -> null
    }

    private fun released(
        panel: Long,
        key: Long,
        function: Long,
        text: Long,
        secondary: Long,
        accent: Long,
        dark: Boolean
    ): Palette {
        val colors = longArrayOf(
            panel, panel, panel, key, text, text, secondary, function, text,
            if (dark) 0xff8FD5A6 else 0xff2C7A4B, if (dark) 0xff003920 else 0xffFFFFFF,
            if (dark) 0x33ffffff else 0x1f000000, 0x00000000, key, text, key,
            if (dark) 0x24ffffff else 0x1f000000, key, accent, if (dark) 0xff000000 else 0xffffffff
        )
        return palette(colors).apply { icon = secondary.toInt() }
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
