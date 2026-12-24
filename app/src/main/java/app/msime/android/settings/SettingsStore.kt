package app.msime.android.settings

import android.content.Context
import android.content.SharedPreferences

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun raw(): SharedPreferences = prefs

    fun getInt(key: String, def: Int): Int = prefs.getInt(key, def)

    fun setInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    fun getBool(key: String, def: Boolean): Boolean = prefs.getBoolean(key, def)

    fun setBool(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    fun getString(key: String, def: String?): String? = prefs.getString(key, def)

    fun setString(key: String, value: String?) {
        prefs.edit().putString(key, value).apply()
    }

    fun keyboardType(): Int = getInt(K_KEYBOARD_TYPE, KEYBOARD_26)

    fun setKeyboardType(value: Int) = setInt(K_KEYBOARD_TYPE, value)

    fun chineseScheme(): Int = getInt(K_CHINESE_SCHEME, SCHEME_QUANPIN)

    fun setChineseScheme(value: Int) = setInt(K_CHINESE_SCHEME, value)

    fun shuangpinScheme(): Int = getInt(K_SHUANGPIN, 0)

    fun setShuangpinScheme(value: Int) = setInt(K_SHUANGPIN, value)

    fun fuzzyRules(): Int = getInt(K_FUZZY, 0)

    fun setFuzzyRules(value: Int) = setInt(K_FUZZY, value)

    fun clipboardEnabled(): Boolean = getBool(K_CLIPBOARD_ENABLED, true)

    fun clipboardLimit(): Int {
        val limit = getInt(K_CLIPBOARD_LIMIT, DEFAULT_CLIPBOARD_LIMIT)
        return if (limit in SettingKeys.AndroidClipboardLimit.ALLOWED) limit else DEFAULT_CLIPBOARD_LIMIT
    }

    fun quickPhraseEnabled(): Boolean = getBool(K_QUICK_PHRASE_ENABLED, true)

    fun popupOnKeyPress(): Boolean = getBool(K_POPUP_ON_KEY_PRESS, true)

    fun hapticMode(): Int = getInt(K_HAPTIC_MODE, FEEDBACK_FOLLOW_SYSTEM)

    fun soundMode(): Int = getInt(K_SOUND_MODE, FEEDBACK_FOLLOW_SYSTEM)

    fun soundVolume(): Int = getInt(K_SOUND_VOLUME, 0)

    fun vibrateMs(): Int = getInt(K_VIBRATE_MS, 0)

    fun vibrateLongMs(): Int = getInt(K_VIBRATE_LONG_MS, 0)

    fun vibrateAmplitude(): Int = getInt(K_VIBRATE_AMPLITUDE, 0)

    fun longPressDelay(): Int = maxOf(100, minOf(700, getInt(K_LONG_PRESS_DELAY, 300)))

    fun swipeSymbolDirection(): Int = getInt(K_SWIPE_SYMBOL_DIRECTION, SWIPE_SYMBOL_DOWN)

    fun spaceSwipeCursor(): Boolean = getBool(K_SPACE_SWIPE_CURSOR, true)

    fun keepUppercase(): Boolean = getBool(K_KEEP_UPPERCASE, false)

    fun expandedGridColumns(): Int = maxOf(3, minOf(6, getInt(K_EXPANDED_GRID_COLUMNS, 4)))

    fun showCandidateComment(): Boolean = getBool(K_SHOW_CANDIDATE_COMMENT, true)

    fun recordCommittedText(text: String?) {
        if (text.isNullOrEmpty()) return
        val chars = text.codePointCount(0, text.length)
        prefs.edit().putInt(K_STATS_CHARS, getInt(K_STATS_CHARS, 0) + chars).apply()
    }

    fun recordKey() {
        prefs.edit().putInt(K_STATS_KEYS, getInt(K_STATS_KEYS, 0) + 1).apply()
    }

    fun recordTypingTime(millis: Long) {
        if (millis <= 0) return
        prefs.edit().putLong(K_STATS_MS, prefs.getLong(K_STATS_MS, 0L) + millis).apply()
    }

    fun statChars(): Int = getInt(K_STATS_CHARS, 0)

    fun statKeys(): Int = getInt(K_STATS_KEYS, 0)

    fun statMillis(): Long = prefs.getLong(K_STATS_MS, 0L)

    fun clearStats() {
        prefs.edit().remove(K_STATS_CHARS).remove(K_STATS_KEYS).remove(K_STATS_MS).apply()
    }

    companion object {
        const val PREFS = "msime_settings"

        const val KEYBOARD_26 = 0
        const val KEYBOARD_9 = 1
        const val KEYBOARD_14 = 2
        const val KEYBOARD_18 = 3

        const val SCHEME_QUANPIN = 0
        const val SCHEME_SHUANGPIN = 1
        const val SCHEME_WUBI = 2
        const val SCHEME_ZHUYIN = 3

        const val K_KEYBOARD_TYPE = "keyboard_type"
        const val K_CHINESE_SCHEME = "chinese_scheme"
        const val K_SHUANGPIN = "shuangpin_scheme"
        const val K_WUBI_VERSION = "wubi_version"
        const val K_HELPCODE_SCHEME = "helpcode_scheme"
        const val K_FUZZY = "fuzzy_rules"
        const val K_ENGLISH_MODE = "english_mode"
        const val K_CLIPBOARD_ENABLED = "clipboard_enabled"
        const val K_CLIPBOARD_LIMIT = "clipboard_limit"
        const val K_QUICK_PHRASES = "quick_phrases"
        const val K_QUICK_PHRASE_ENABLED = "quick_phrase_enabled"
        const val K_VIBRATE = "vibrate"
        const val K_SOUND = "sound"

        const val K_POPUP_ON_KEY_PRESS = "popup_on_key_press"
        const val K_HAPTIC_MODE = "haptic_mode"
        const val K_SOUND_MODE = "sound_mode"
        const val K_SOUND_VOLUME = "sound_volume"
        const val K_VIBRATE_MS = "vibrate_ms"
        const val K_VIBRATE_LONG_MS = "vibrate_long_ms"
        const val K_VIBRATE_AMPLITUDE = "vibrate_amplitude"
        const val K_LONG_PRESS_DELAY = "long_press_delay"
        const val K_SWIPE_SYMBOL_DIRECTION = "swipe_symbol_direction"
        const val K_SPACE_SWIPE_CURSOR = "space_swipe_cursor"
        const val K_KEEP_UPPERCASE = "keep_uppercase"
        const val K_EXPANDED_GRID_COLUMNS = "expanded_grid_columns"
        const val K_SHOW_CANDIDATE_COMMENT = "show_candidate_comment"

        const val FEEDBACK_FOLLOW_SYSTEM = 0
        const val FEEDBACK_ENABLED = 1
        const val FEEDBACK_DISABLED = 2

        const val SWIPE_SYMBOL_NONE = 0
        const val SWIPE_SYMBOL_DOWN = 1
        const val SWIPE_SYMBOL_UP = 2

        @JvmField val CLIPBOARD_LIMITS = intArrayOf(50, 100, 200, 500, 1000)
        const val DEFAULT_CLIPBOARD_LIMIT = 50

        const val K_STATS_CHARS = "stats_chars"
        const val K_STATS_KEYS = "stats_keys"
        const val K_STATS_MS = "stats_ms"
    }
}
