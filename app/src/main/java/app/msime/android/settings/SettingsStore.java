package app.msime.android.settings;

import android.content.Context;
import android.content.SharedPreferences;

/** Persistent settings shared by the IME service and the settings screens. */
public final class SettingsStore {
    public static final String PREFS = "msime_settings";

    // Keyboard types
    public static final int KEYBOARD_26 = 0;
    public static final int KEYBOARD_9 = 1;
    public static final int KEYBOARD_14 = 2;
    public static final int KEYBOARD_18 = 3;

    // Chinese schemes (26-key keyboard)
    public static final int SCHEME_QUANPIN = 0;
    public static final int SCHEME_SHUANGPIN = 1;
    public static final int SCHEME_WUBI = 2;
    public static final int SCHEME_ZHUYIN = 3;

    public static final String K_KEYBOARD_TYPE = "keyboard_type";
    public static final String K_CHINESE_SCHEME = "chinese_scheme";
    public static final String K_SHUANGPIN = "shuangpin_scheme";
    public static final String K_WUBI_VERSION = "wubi_version";
    public static final String K_HELPCODE_SCHEME = "helpcode_scheme";
    public static final String K_FUZZY = "fuzzy_rules";
    public static final String K_ENGLISH_MODE = "english_mode";
    public static final String K_CLIPBOARD_ENABLED = "clipboard_enabled";
    public static final String K_CLIPBOARD_LIMIT = "clipboard_limit";
    public static final String K_QUICK_PHRASES = "quick_phrases";
    public static final String K_QUICK_PHRASE_ENABLED = "quick_phrase_enabled";
    public static final String K_VIBRATE = "vibrate";
    public static final String K_SOUND = "sound";

    // Interaction / feedback preferences (ported from fcitx5-android AppPrefs).
    public static final String K_POPUP_ON_KEY_PRESS = "popup_on_key_press";
    public static final String K_HAPTIC_MODE = "haptic_mode";
    public static final String K_SOUND_MODE = "sound_mode";
    public static final String K_SOUND_VOLUME = "sound_volume";
    public static final String K_VIBRATE_MS = "vibrate_ms";
    public static final String K_VIBRATE_LONG_MS = "vibrate_long_ms";
    public static final String K_VIBRATE_AMPLITUDE = "vibrate_amplitude";
    public static final String K_LONG_PRESS_DELAY = "long_press_delay";
    public static final String K_SWIPE_SYMBOL_DIRECTION = "swipe_symbol_direction";
    public static final String K_SPACE_SWIPE_CURSOR = "space_swipe_cursor";
    public static final String K_KEEP_UPPERCASE = "keep_uppercase";
    public static final String K_EXPANDED_GRID_COLUMNS = "expanded_grid_columns";
    public static final String K_SHOW_CANDIDATE_COMMENT = "show_candidate_comment";

    // Input feedback modes: 0 = following system, 1 = enabled, 2 = disabled
    public static final int FEEDBACK_FOLLOW_SYSTEM = 0;
    public static final int FEEDBACK_ENABLED = 1;
    public static final int FEEDBACK_DISABLED = 2;

    // Swipe symbol direction: 0 = off, 1 = down, 2 = up
    public static final int SWIPE_SYMBOL_NONE = 0;
    public static final int SWIPE_SYMBOL_DOWN = 1;
    public static final int SWIPE_SYMBOL_UP = 2;

    // Clipboard history limits from ../msime crates/client-core/src/clipboard.rs
    public static final int[] CLIPBOARD_LIMITS = {50, 100, 200, 500, 1000};
    public static final int DEFAULT_CLIPBOARD_LIMIT = 50;

    private final SharedPreferences prefs;

    public SettingsStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public SharedPreferences raw() { return prefs; }

    public int getInt(String key, int def) { return prefs.getInt(key, def); }
    public void setInt(String key, int value) { prefs.edit().putInt(key, value).apply(); }
    public boolean getBool(String key, boolean def) { return prefs.getBoolean(key, def); }
    public void setBool(String key, boolean value) { prefs.edit().putBoolean(key, value).apply(); }
    public String getString(String key, String def) { return prefs.getString(key, def); }
    public void setString(String key, String value) { prefs.edit().putString(key, value).apply(); }

    public int keyboardType() { return getInt(K_KEYBOARD_TYPE, KEYBOARD_26); }
    public void setKeyboardType(int value) { setInt(K_KEYBOARD_TYPE, value); }

    public int chineseScheme() { return getInt(K_CHINESE_SCHEME, SCHEME_QUANPIN); }
    public void setChineseScheme(int value) { setInt(K_CHINESE_SCHEME, value); }

    public int shuangpinScheme() { return getInt(K_SHUANGPIN, 0); }
    public void setShuangpinScheme(int value) { setInt(K_SHUANGPIN, value); }

    public int fuzzyRules() { return getInt(K_FUZZY, 0); }
    public void setFuzzyRules(int value) { setInt(K_FUZZY, value); }

    public boolean clipboardEnabled() { return getBool(K_CLIPBOARD_ENABLED, true); }
    public int clipboardLimit() {
        int limit = getInt(K_CLIPBOARD_LIMIT, DEFAULT_CLIPBOARD_LIMIT);
        return Math.max(CLIPBOARD_LIMITS[0], Math.min(CLIPBOARD_LIMITS[CLIPBOARD_LIMITS.length - 1], limit));
    }

    public boolean quickPhraseEnabled() { return getBool(K_QUICK_PHRASE_ENABLED, true); }

    // ----- interaction / feedback -----
    public boolean popupOnKeyPress() { return getBool(K_POPUP_ON_KEY_PRESS, true); }
    public int hapticMode() { return getInt(K_HAPTIC_MODE, FEEDBACK_FOLLOW_SYSTEM); }
    public int soundMode() { return getInt(K_SOUND_MODE, FEEDBACK_FOLLOW_SYSTEM); }
    public int soundVolume() { return getInt(K_SOUND_VOLUME, 0); }
    public int vibrateMs() { return getInt(K_VIBRATE_MS, 0); }
    public int vibrateLongMs() { return getInt(K_VIBRATE_LONG_MS, 0); }
    public int vibrateAmplitude() { return getInt(K_VIBRATE_AMPLITUDE, 0); }
    public int longPressDelay() {
        int value = getInt(K_LONG_PRESS_DELAY, 300);
        return Math.max(100, Math.min(700, value));
    }
    public int swipeSymbolDirection() { return getInt(K_SWIPE_SYMBOL_DIRECTION, SWIPE_SYMBOL_DOWN); }
    public boolean spaceSwipeCursor() { return getBool(K_SPACE_SWIPE_CURSOR, true); }
    public boolean keepUppercase() { return getBool(K_KEEP_UPPERCASE, false); }
    public int expandedGridColumns() {
        int value = getInt(K_EXPANDED_GRID_COLUMNS, 4);
        return Math.max(3, Math.min(6, value));
    }
    public boolean showCandidateComment() { return getBool(K_SHOW_CANDIDATE_COMMENT, true); }

    // ----- input statistics (local only) -----
    public static final String K_STATS_CHARS = "stats_chars";
    public static final String K_STATS_KEYS = "stats_keys";
    public static final String K_STATS_MS = "stats_ms";

    public void recordCommittedText(String text) {
        if (text == null || text.isEmpty()) return;
        int chars = text.codePointCount(0, text.length());
        prefs.edit().putInt(K_STATS_CHARS, getInt(K_STATS_CHARS, 0) + chars).apply();
    }

    public void recordKey() {
        prefs.edit().putInt(K_STATS_KEYS, getInt(K_STATS_KEYS, 0) + 1).apply();
    }

    public void recordTypingTime(long millis) {
        if (millis <= 0) return;
        prefs.edit().putLong(K_STATS_MS, prefs.getLong(K_STATS_MS, 0L) + millis).apply();
    }

    public int statChars() { return getInt(K_STATS_CHARS, 0); }
    public int statKeys() { return getInt(K_STATS_KEYS, 0); }
    public long statMillis() { return prefs.getLong(K_STATS_MS, 0L); }

    public void clearStats() {
        prefs.edit().remove(K_STATS_CHARS).remove(K_STATS_KEYS).remove(K_STATS_MS).apply();
    }
}
