/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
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
import app.msime.android.skin.BuiltInTheme
import app.msime.android.skin.Look
import app.msime.android.skin.SkinChoice
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.ThemeColors
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeTonalSpot

object ThemeManager {
    const val PREFS = SettingsStore.PREFS

    const val KB_THEME_AUTO = "auto"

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
    val KEYBOARD_THEME_IDS = SettingKeys.AndroidKeyboardTheme.VALUES.toTypedArray()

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
        return builtin(id) ?: materialYouPalette(context)
    }

    fun selectedTab(context: Context): Pair<Int, Int>? = keyboardSkin(context)?.let(SkinPalette::selectedTab)

    fun releasedBackground(context: Context): Int? {
        val theme = look(context) as? Look.Theme ?: return null
        return BuiltInTheme.of(theme.id)?.takeIf { it.released }?.let { painted(it).keyboardColor }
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

    internal fun builtin(id: String): Palette? = BuiltInTheme.of(id)?.let(::painted)

    private fun painted(theme: BuiltInTheme): Palette = when (val colors = theme.colors) {
        is ThemeColors.Full -> palette(colors)
        is ThemeColors.Released -> released(colors, theme.dark)
    }

    private fun released(source: ThemeColors.Released, dark: Boolean): Palette = with(source) {
        val colors = ThemeColors.Full(
            panel, panel, panel, key, text, text, secondary, function, text,
            if (dark) 0xff8FD5A6 else 0xff2C7A4B, if (dark) 0xff003920 else 0xffFFFFFF,
            if (dark) 0x33ffffff else 0x1f000000, 0x00000000, key, text, key,
            if (dark) 0x24ffffff else 0x1f000000, key, accent, if (dark) 0xff000000 else 0xffffffff
        )
        palette(colors).apply { icon = secondary.toInt() }
    }

    private fun palette(colors: ThemeColors.Full): Palette {
        val p = Palette()
        p.backgroundColor = colors.background.toInt()
        p.barColor = colors.bar.toInt()
        p.keyboardColor = colors.keyboard.toInt()
        p.keyBackground = colors.keyBackground.toInt()
        p.keyText = colors.keyText.toInt()
        p.candidateText = colors.candidateText.toInt()
        p.candidateComment = colors.candidateComment.toInt()
        p.altKeyBackground = colors.altKeyBackground.toInt()
        p.altKeyText = colors.altKeyText.toInt()
        p.accentKeyBackground = colors.accentKeyBackground.toInt()
        p.accentKeyText = colors.accentKeyText.toInt()
        p.keyPressHighlight = colors.keyPressHighlight.toInt()
        p.keyShadow = colors.keyShadow.toInt()
        p.popupBackground = colors.popupBackground.toInt()
        p.popupText = colors.popupText.toInt()
        p.spaceBar = colors.spaceBar.toInt()
        p.divider = colors.divider.toInt()
        p.clipboardEntry = colors.clipboardEntry.toInt()
        p.activeBackground = colors.activeBackground.toInt()
        p.activeForeground = colors.activeForeground.toInt()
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
