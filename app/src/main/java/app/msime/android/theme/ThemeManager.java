/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Theme tokens and keyboard theme presets are adapted from
 * fcitx5-android data/theme/Theme.kt, ThemePreset.kt and ThemePrefs.kt.
 */
package app.msime.android.theme;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.DynamicColorsOptions;
import com.google.android.material.color.utilities.DynamicScheme;
import com.google.android.material.color.utilities.Hct;
import com.google.android.material.color.utilities.MaterialDynamicColors;
import com.google.android.material.color.utilities.SchemeTonalSpot;
import com.google.android.material.color.utilities.TonalPalette;

/**
 * Colour system shared by the app UI and the custom-drawn IME.
 *
 * <p>Two layers:
 * <ul>
 *   <li>App layer: Material You dynamic scheme seeded from the system accent
 *       (auto) or one of the manual preset colours.</li>
 *   <li>Keyboard layer: either the Material You derived palette ("跟随应用")
 *       or one of the built-in keyboard themes ported from fcitx5-android
 *       ({@code MaterialLight}, {@code MaterialDark}, {@code PixelLight},
 *       {@code PixelDark}, {@code NordDark}, {@code AMOLEDBlack},
 *       {@code TransparentDark}).</li>
 * </ul>
 */
public final class ThemeManager {

    public static final String PREFS = "msime_settings";
    public static final String K_THEME_AUTO = "theme_auto";
    public static final String K_THEME_SEED = "theme_seed";

    // Keyboard appearance preferences (ported from fcitx5-android ThemePrefs).
    public static final String K_KEYBOARD_THEME = "keyboard_theme";
    public static final String K_KEY_BORDER = "key_border";
    public static final String K_KEY_BORDER_STROKE = "key_border_stroke";
    public static final String K_KEY_RADIUS = "key_radius";
    public static final String K_KEY_H_MARGIN = "key_h_margin";
    public static final String K_KEY_V_MARGIN = "key_v_margin";
    public static final String K_KEYBOARD_HEIGHT_PERCENT = "keyboard_height_percent";

    public static final String KB_THEME_AUTO = "auto";

    public static final int DEFAULT_SEED = 0xFF2E6B4F; // 水杉绿

    public static final String[] PRESET_NAMES = {
            "水杉绿", "靛蓝", "紫藤", "樱花", "琥珀", "青碧", "石墨", "玫红"};
    public static final int[] PRESET_COLORS = {
            0xFF2E6B4F, 0xFF1A73E8, 0xFF6750A4, 0xFFC2185B,
            0xFFB26A00, 0xFF00796B, 0xFF5F6368, 0xFFAD1457};

    /** Keyboard theme ids shown in settings (first entry = follow Material You). */
    public static final String[] KEYBOARD_THEME_IDS = {
            KB_THEME_AUTO, "material_light", "material_dark",
            "pixel_light", "pixel_dark", "nord_dark", "amoled_black", "transparent_dark"};
    public static final String[] KEYBOARD_THEME_NAMES = {
            "跟随应用（Material You）", "Material Light", "Material Dark",
            "Pixel Light", "Pixel Dark", "Nord Dark", "AMOLED 黑", "透明深色"};

    private ThemeManager() {}

    public static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isAuto(Context context) {
        return prefs(context).getBoolean(K_THEME_AUTO, true);
    }

    public static void setAuto(Context context, boolean auto) {
        prefs(context).edit().putBoolean(K_THEME_AUTO, auto).apply();
    }

    public static int manualSeed(Context context) {
        return prefs(context).getInt(K_THEME_SEED, DEFAULT_SEED);
    }

    public static void setManualSeed(Context context, int color) {
        prefs(context).edit().putInt(K_THEME_SEED, color).apply();
    }

    public static boolean isDark(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Effective seed colour for the current mode. */
    public static int seed(Context context) {
        if (!isAuto(context)) return manualSeed(context);
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                return context.getColor(android.R.color.system_accent1_500);
            } catch (Exception ignored) {
            }
        }
        return DEFAULT_SEED;
    }

    /** Material 3 tonal scheme for the current seed + dark mode. */
    public static DynamicScheme scheme(Context context) {
        return new SchemeTonalSpot(Hct.fromInt(seed(context)), isDark(context), 0.0);
    }

    // ------------------------------------------------------------------
    // Keyboard appearance preferences
    // ------------------------------------------------------------------

    public static String keyboardTheme(Context context) {
        String value = prefs(context).getString(K_KEYBOARD_THEME, KB_THEME_AUTO);
        return value == null ? KB_THEME_AUTO : value;
    }

    public static void setKeyboardTheme(Context context, String id) {
        prefs(context).edit().putString(K_KEYBOARD_THEME, id).apply();
    }

    public static int keyboardThemeIndex(Context context) {
        String id = keyboardTheme(context);
        for (int i = 0; i < KEYBOARD_THEME_IDS.length; i++) {
            if (KEYBOARD_THEME_IDS[i].equals(id)) return i;
        }
        return 0;
    }

    public static boolean keyBorder(Context context) {
        return prefs(context).getBoolean(K_KEY_BORDER, false);
    }

    public static void setKeyBorder(Context context, boolean value) {
        prefs(context).edit().putBoolean(K_KEY_BORDER, value).apply();
    }

    public static boolean keyBorderStroke(Context context) {
        return prefs(context).getBoolean(K_KEY_BORDER_STROKE, false);
    }

    public static void setKeyBorderStroke(Context context, boolean value) {
        prefs(context).edit().putBoolean(K_KEY_BORDER_STROKE, value).apply();
    }

    public static int keyRadiusDp(Context context) {
        return prefs(context).getInt(K_KEY_RADIUS, 6);
    }

    public static void setKeyRadiusDp(Context context, int value) {
        prefs(context).edit().putInt(K_KEY_RADIUS, Math.max(0, Math.min(24, value))).apply();
    }

    public static int keyHMarginDp(Context context) {
        return prefs(context).getInt(K_KEY_H_MARGIN, 0);
    }

    public static void setKeyHMarginDp(Context context, int value) {
        prefs(context).edit().putInt(K_KEY_H_MARGIN, Math.max(0, Math.min(12, value))).apply();
    }

    public static int keyVMarginDp(Context context) {
        return prefs(context).getInt(K_KEY_V_MARGIN, 0);
    }

    public static void setKeyVMarginDp(Context context, int value) {
        prefs(context).edit().putInt(K_KEY_V_MARGIN, Math.max(0, Math.min(12, value))).apply();
    }

    /** 0 = automatic (Gboard measured height), otherwise percentage of screen height. */
    public static int keyboardHeightPercent(Context context) {
        return prefs(context).getInt(K_KEYBOARD_HEIGHT_PERCENT, 0);
    }

    public static void setKeyboardHeightPercent(Context context, int value) {
        prefs(context).edit().putInt(K_KEYBOARD_HEIGHT_PERCENT, Math.max(0, Math.min(60, value))).apply();
    }

    // ------------------------------------------------------------------
    // Palette tokens (ported from fcitx5-android Theme)
    // ------------------------------------------------------------------

    /** Keyboard / candidate / panel colours (fcitx5 Theme token set + app surfaces). */
    public static final class Palette {
        // fcitx5 Theme tokens
        public int backgroundColor;
        public int barColor;
        public int keyboardColor;
        public int keyBackground;
        public int keyText;
        public int candidateText;
        public int candidateLabel;
        public int candidateComment;
        public int altKeyBackground;
        public int altKeyText;
        public int accentKeyBackground;
        public int accentKeyText;
        public int keyPressHighlight;
        public int keyShadow;
        public int popupBackground;
        public int popupText;
        public int spaceBar;
        public int divider;
        public int clipboardEntry;
        public int activeBackground;
        public int activeForeground;
        public int keyBorderColor;

        // Legacy / Gboard-style aliases used by existing custom-drawn views
        public int panelBg;
        public int key;
        public int keyPressed;
        public int fn;
        public int fnPressed;
        public int text;
        public int hint;
        public int icon;

        // App surfaces
        public int surface;
        public int surfaceContainerLow;
        public int surfaceContainer;
        public int onSurface;
        public int onSurfaceVariant;
        public int primary;
        public int primaryContainer;
        public int onPrimaryContainer;
        public int secondaryContainer;
        public int onSecondaryContainer;
        public int outline;
        public int outlineVariant;
    }

    /** App surface colours from the Material You scheme (used by Activities). */
    public static Palette palette(Context context) {
        DynamicScheme s = scheme(context);
        MaterialDynamicColors m = new MaterialDynamicColors();
        Palette pal = new Palette();
        pal.surface = m.surface().getArgb(s);
        pal.surfaceContainerLow = m.surfaceContainerLow().getArgb(s);
        pal.surfaceContainer = m.surfaceContainer().getArgb(s);
        pal.onSurface = m.onSurface().getArgb(s);
        pal.onSurfaceVariant = m.onSurfaceVariant().getArgb(s);
        pal.primary = m.primary().getArgb(s);
        pal.primaryContainer = m.primaryContainer().getArgb(s);
        pal.onPrimaryContainer = m.onPrimaryContainer().getArgb(s);
        pal.secondaryContainer = m.secondaryContainer().getArgb(s);
        pal.onSecondaryContainer = m.onSecondaryContainer().getArgb(s);
        pal.outline = m.outline().getArgb(s);
        pal.outlineVariant = m.outlineVariant().getArgb(s);
        return pal;
    }

    /** Keyboard palette for the currently selected keyboard theme. */
    public static Palette keyboardPalette(Context context) {
        String id = keyboardTheme(context);
        if (!KB_THEME_AUTO.equals(id)) {
            Palette builtin = builtin(id);
            if (builtin != null) return builtin;
        }
        return materialYouPalette(context);
    }

    /** Material You derived keyboard palette (existing Gboard-style tokens). */
    private static Palette materialYouPalette(Context context) {
        DynamicScheme s = scheme(context);
        MaterialDynamicColors m = new MaterialDynamicColors();
        boolean dark = isDark(context);
        TonalPalette n = s.neutralPalette;
        TonalPalette nv = s.neutralVariantPalette;
        TonalPalette p = s.primaryPalette;
        Palette pal = new Palette();
        pal.backgroundColor = n.tone(dark ? 12 : 93);
        pal.barColor = n.tone(dark ? 12 : 93);
        pal.keyboardColor = n.tone(dark ? 12 : 93);
        pal.keyBackground = dark ? n.tone(17) : n.tone(100);
        pal.keyText = dark ? n.tone(90) : n.tone(10);
        pal.candidateText = dark ? n.tone(90) : n.tone(10);
        pal.candidateLabel = dark ? n.tone(80) : n.tone(30);
        pal.candidateComment = dark ? nv.tone(80) : nv.tone(30);
        pal.altKeyBackground = dark ? p.tone(25) : p.tone(90);
        pal.altKeyText = dark ? n.tone(90) : n.tone(10);
        pal.accentKeyBackground = dark ? p.tone(30) : p.tone(90);
        pal.accentKeyText = dark ? n.tone(90) : n.tone(10);
        pal.keyPressHighlight = dark ? 0x33FFFFFF : 0x1F000000;
        pal.keyShadow = 0x00000000;
        pal.popupBackground = dark ? n.tone(22) : n.tone(98);
        pal.popupText = dark ? n.tone(90) : n.tone(10);
        pal.spaceBar = dark ? n.tone(17) : n.tone(100);
        pal.divider = dark ? nv.tone(30) : nv.tone(80);
        pal.clipboardEntry = dark ? n.tone(17) : n.tone(100);
        pal.activeBackground = m.primary().getArgb(s);
        pal.activeForeground = m.onPrimary().getArgb(s);
        pal.keyBorderColor = pal.divider;

        // Legacy aliases
        pal.panelBg = pal.keyboardColor;
        pal.key = pal.keyBackground;
        pal.keyPressed = dark ? p.tone(30) : p.tone(90);
        pal.fn = pal.altKeyBackground;
        pal.fnPressed = dark ? p.tone(35) : p.tone(80);
        pal.text = pal.keyText;
        pal.hint = pal.candidateComment;
        pal.icon = pal.keyText;
        return pal;
    }

    private static Palette builtin(String id) {
        switch (id) {
            case "material_light":
                return builtin("MaterialLight", false,
                        0xffeceff1, 0xffe4e7e9, 0xffeceff1, 0xfffbfbfc, 0xff37474f,
                        0xff37474f, 0xff7a858a, 0xffdfe2e4, 0xff7a858a,
                        0xff5cb5ab, 0xffffffff, 0x1f000000, 0xffc0c3c4,
                        0xffd9dbdd, 0xff37474f, 0xffc9ced1, 0x1f000000,
                        0xfffbfbfc, 0xff80cbc4, 0xff37474f);
            case "material_dark":
                return builtin("MaterialDark", true,
                        0xff263238, 0xff21272b, 0xff263238, 0xff404a50, 0xffd9dbdc,
                        0xffd9dbdc, 0xffadb1b3, 0xff313c42, 0xffadb1b3,
                        0xff6eaca8, 0xffffffff, 0x33ffffff, 0xff1f292e,
                        0xff3c474c, 0xffffffff, 0xff3b464c, 0x1fffffff,
                        0xff404a50, 0xff4db6ac, 0xffffffff);
            case "pixel_light":
                return builtin("PixelLight", false,
                        0xffeeeeee, 0xffeeeeee, 0xfffafafa, 0xffffffff, 0xff212121,
                        0xff212121, 0xff6e6e6e, 0xffe1e1e1, 0xff6e6e6e,
                        0xff4285f4, 0xffffffff, 0x1f000000, 0xffc2c2c2,
                        0xffeeeeee, 0xff212121, 0xffdbdbdb, 0x1f000000,
                        0xffffffff, 0xff5e97f6, 0xffffffff);
            case "pixel_dark":
                return builtin("PixelDark", true,
                        0xff2d2d2d, 0xff373737, 0xff2d2d2d, 0xff464646, 0xfffafafa,
                        0xfffafafa, 0xffacacac, 0xff373737, 0xffacacac,
                        0xff5e97f6, 0xffffffff, 0x33ffffff, 0xff252525,
                        0xff373737, 0xfffafafa, 0xff4a4a4a, 0x1fffffff,
                        0xff464646, 0xff5e97f6, 0xfffafafa);
            case "nord_dark":
                return builtin("NordDark", true,
                        0xff2E3440, 0xff434C5E, 0xff2E3440, 0xff4C566A, 0xffECEFF4,
                        0xffECEFF4, 0xffD8DEE9, 0xff3B4252, 0xffD8DEE9,
                        0xff88C0D0, 0xff2E3440, 0x33ffffff, 0xff434C5E,
                        0xff434C5E, 0xffECEFF4, 0xff4C566A, 0x1fffffff,
                        0xff4C566A, 0xff88C0D0, 0xff2E3440);
            case "amoled_black":
                return builtin("AMOLEDBlack", true,
                        0xff000000, 0xff373737, 0xff000000, 0xff2e2e2e, 0xffffffff,
                        0xffffffff, 0xffa1a1a1, 0xff141414, 0xffa1a1a1,
                        0xff80cbc4, 0xffffffff, 0x33ffffff, 0xff000000,
                        0xff373737, 0xffffffff, 0xff727272, 0x1fffffff,
                        0xff2e2e2e, 0xff26a69a, 0xffffffff);
            case "transparent_dark":
                return builtin("TransparentDark", true,
                        0xff2d2d2d, 0x4c000000, 0x00000000, 0x4bffffff, 0xffffffff,
                        0xffffffff, 0xc9ffffff, 0x0cffffff, 0xc9ffffff,
                        0xff5e97f6, 0xffffffff, 0x1f000000, 0x00000000,
                        0xff373737, 0xfffafafa, 0x4bffffff, 0x1fffffff,
                        0x32ffffff, 0xff5e97f6, 0xfffafafa);
            default:
                return null;
        }
    }

    private static Palette builtin(String name, boolean dark,
                                   int backgroundColor, int barColor, int keyboardColor,
                                   int keyBackground, int keyText,
                                   int candidateText, int candidateComment,
                                   int altKeyBackground, int altKeyText,
                                   int accentKeyBackground, int accentKeyText,
                                   int keyPressHighlight, int keyShadow,
                                   int popupBackground, int popupText,
                                   int spaceBar, int divider,
                                   int clipboardEntry, int activeBackground, int activeForeground) {
        Palette p = new Palette();
        p.backgroundColor = backgroundColor;
        p.barColor = barColor;
        p.keyboardColor = keyboardColor;
        p.keyBackground = keyBackground;
        p.keyText = keyText;
        p.candidateText = candidateText;
        p.candidateLabel = candidateText;
        p.candidateComment = candidateComment;
        p.altKeyBackground = altKeyBackground;
        p.altKeyText = altKeyText;
        p.accentKeyBackground = accentKeyBackground;
        p.accentKeyText = accentKeyText;
        p.keyPressHighlight = keyPressHighlight;
        p.keyShadow = keyShadow;
        p.popupBackground = popupBackground;
        p.popupText = popupText;
        p.spaceBar = spaceBar;
        p.divider = divider;
        p.clipboardEntry = clipboardEntry;
        p.activeBackground = activeBackground;
        p.activeForeground = activeForeground;
        p.keyBorderColor = divider;

        // Legacy aliases
        p.panelBg = keyboardColor;
        p.key = keyBackground;
        p.keyPressed = altKeyBackground;
        p.fn = altKeyBackground;
        p.fnPressed = accentKeyBackground;
        p.text = keyText;
        p.hint = candidateComment;
        p.icon = keyText;
        return p;
    }

    /** Applies the Material 3 dynamic scheme (content-based seed) to an Activity. */
    public static void applyToActivity(Activity activity) {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                DynamicColorsOptions options = new DynamicColorsOptions.Builder()
                        .setContentBasedSource(seed(activity))
                        .build();
                DynamicColors.applyToActivityIfAvailable(activity, options);
            } catch (Throwable ignored) {
            }
        }
    }
}
