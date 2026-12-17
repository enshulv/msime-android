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
    public int clipboardLimit() { return getInt(K_CLIPBOARD_LIMIT, 30); }

    public boolean quickPhraseEnabled() { return getBool(K_QUICK_PHRASE_ENABLED, true); }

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
