package app.msime.android.theme;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.os.Build;

import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.DynamicColorsOptions;
import com.google.android.material.color.utilities.DynamicScheme;
import com.google.android.material.color.utilities.Hct;
import com.google.android.material.color.utilities.MaterialDynamicColors;
import com.google.android.material.color.utilities.SchemeTonalSpot;
import com.google.android.material.color.utilities.TonalPalette;

/**
 * Material You colour system shared by the app UI and the custom-drawn IME.
 *
 * - Auto mode ("跟随系统取色"): seeds the tonal palette from the system
 *   dynamic accent (android.R.color.system_accent1_500, API 31+).
 * - Manual mode: seeds it from one of the preset colours in the settings page.
 *
 * Activities get the full Material 3 dynamic scheme through
 * DynamicColors.applyToActivityIfAvailable(content-based seed); the keyboard,
 * candidate strip and panels derive their Gboard-style colours from the same
 * SchemeTonalSpot so everything stays in one palette.
 */
public final class ThemeManager {

    public static final String PREFS = "msime_settings";
    public static final String K_THEME_AUTO = "theme_auto";
    public static final String K_THEME_SEED = "theme_seed";

    public static final int DEFAULT_SEED = 0xFF2E6B4F; // 水杉绿

    public static final String[] PRESET_NAMES = {
            "水杉绿", "靛蓝", "紫藤", "樱花", "琥珀", "青碧", "石墨", "玫红"};
    public static final int[] PRESET_COLORS = {
            0xFF2E6B4F, 0xFF1A73E8, 0xFF6750A4, 0xFFC2185B,
            0xFFB26A00, 0xFF00796B, 0xFF5F6368, 0xFFAD1457};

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

    /** Keyboard / candidate / panel colours derived from the scheme. */
    public static final class Palette {
        public int panelBg;
        public int key;
        public int keyPressed;
        public int fn;
        public int fnPressed;
        public int text;
        public int hint;
        public int icon;
        public int divider;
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

    public static Palette palette(Context context) {
        DynamicScheme s = scheme(context);
        MaterialDynamicColors m = new MaterialDynamicColors();
        boolean dark = isDark(context);
        TonalPalette n = s.neutralPalette;
        TonalPalette nv = s.neutralVariantPalette;
        TonalPalette p = s.primaryPalette;
        Palette pal = new Palette();
        // Gboard keyboard tokens (verified against Gboard's dynamic palette).
        pal.panelBg = n.tone(dark ? 12 : 93);
        pal.key = dark ? n.tone(17) : n.tone(100);
        pal.keyPressed = dark ? p.tone(30) : p.tone(90);
        pal.fn = dark ? p.tone(25) : p.tone(90);
        pal.fnPressed = dark ? p.tone(35) : p.tone(80);
        pal.text = dark ? n.tone(90) : n.tone(10);
        pal.hint = dark ? nv.tone(80) : nv.tone(30);
        pal.icon = pal.text;
        pal.divider = dark ? nv.tone(30) : nv.tone(80);
        // App surfaces.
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
