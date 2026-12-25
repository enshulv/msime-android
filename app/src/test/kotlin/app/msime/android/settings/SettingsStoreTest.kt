package app.msime.android.settings

import app.msime.android.testing.FakeContext
import app.msime.android.testing.assertMatchesGolden
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoreTest {
    private val context = FakeContext()
    private val store = SettingsStore(context)
    private val values get() = context.preferences("msime_settings").values

    private fun snapshot() = with(store) {
        listOf(
            "keyboardType" to keyboardType(),
            "chineseScheme" to chineseScheme(),
            "shuangpinScheme" to shuangpinScheme(),
            "fuzzyRules" to fuzzyRules(),
            "clipboardEnabled" to clipboardEnabled(),
            "clipboardLimit" to clipboardLimit(),
            "quickPhraseEnabled" to quickPhraseEnabled(),
            "popupOnKeyPress" to popupOnKeyPress(),
            "hapticMode" to hapticMode(),
            "soundMode" to soundMode(),
            "soundVolume" to soundVolume(),
            "vibrateMs" to vibrateMs(),
            "vibrateLongMs" to vibrateLongMs(),
            "vibrateAmplitude" to vibrateAmplitude(),
            "longPressDelay" to longPressDelay(),
            "swipeSymbolDirection" to swipeSymbolDirection(),
            "spaceSwipeCursor" to spaceSwipeCursor(),
            "keepUppercase" to keepUppercase(),
            "expandedGridColumns" to expandedGridColumns(),
            "showCandidateComment" to showCandidateComment(),
            "statChars" to statChars(),
            "statKeys" to statKeys(),
            "statMillis" to statMillis()
        ).joinToString("") { "${it.first}=${it.second}\n" }
    }

    @Test
    fun defaultsMatchGolden() {
        assertMatchesGolden("settings-defaults", snapshot())
        assertTrue(values.isEmpty())
    }

    @Test
    fun namesAndNumbersMatchGolden() {
        val names = listOf(
            SettingsStore.K_KEYBOARD_TYPE, SettingsStore.K_CHINESE_SCHEME, SettingsStore.K_SHUANGPIN,
            SettingsStore.K_WUBI_VERSION, SettingsStore.K_HELPCODE_SCHEME, SettingsStore.K_FUZZY,
            SettingsStore.K_ENGLISH_MODE, SettingsStore.K_CLIPBOARD_ENABLED, SettingsStore.K_CLIPBOARD_LIMIT,
            SettingsStore.K_QUICK_PHRASES, SettingsStore.K_QUICK_PHRASE_ENABLED, SettingsStore.K_VIBRATE,
            SettingsStore.K_SOUND, SettingsStore.K_POPUP_ON_KEY_PRESS, SettingsStore.K_HAPTIC_MODE,
            SettingsStore.K_SOUND_MODE, SettingsStore.K_SOUND_VOLUME, SettingsStore.K_VIBRATE_MS,
            SettingsStore.K_VIBRATE_LONG_MS, SettingsStore.K_VIBRATE_AMPLITUDE, SettingsStore.K_LONG_PRESS_DELAY,
            SettingsStore.K_SWIPE_SYMBOL_DIRECTION, SettingsStore.K_SPACE_SWIPE_CURSOR,
            SettingsStore.K_KEEP_UPPERCASE, SettingsStore.K_EXPANDED_GRID_COLUMNS,
            SettingsStore.K_SHOW_CANDIDATE_COMMENT, SettingsStore.K_STATS_CHARS, SettingsStore.K_STATS_KEYS,
            SettingsStore.K_STATS_MS, SettingsStore.PREFS
        )
        val numbers = listOf(
            SettingsStore.KEYBOARD_26, SettingsStore.KEYBOARD_9, SettingsStore.KEYBOARD_14,
            SettingsStore.KEYBOARD_18, SettingsStore.SCHEME_QUANPIN, SettingsStore.SCHEME_SHUANGPIN,
            SettingsStore.SCHEME_WUBI, SettingsStore.SCHEME_ZHUYIN, SettingsStore.FEEDBACK_FOLLOW_SYSTEM,
            SettingsStore.FEEDBACK_ENABLED, SettingsStore.FEEDBACK_DISABLED, SettingsStore.SWIPE_SYMBOL_NONE,
            SettingsStore.SWIPE_SYMBOL_DOWN, SettingsStore.SWIPE_SYMBOL_UP, SettingsStore.DEFAULT_CLIPBOARD_LIMIT
        )
        assertMatchesGolden(
            "settings-names",
            (names + numbers + SettingsStore.CLIPBOARD_LIMITS.toList()).joinToString("") { "$it\n" }
        )
    }

    @Test
    fun clampedReadsLeaveTheStoredValue() {
        fun clamped(key: String, read: () -> Int, vararg inputs: Int) = inputs.map { input ->
            values[key] = input
            val result = read()
            assertEquals(input, values[key])
            result
        }
        assertEquals(
            listOf(50, 50, 100, 200, 500, 1000),
            clamped("clipboard_limit", { store.clipboardLimit() }, 0, 50, 100, 200, 500, 1000)
        )
        assertEquals(
            listOf(50, 50, 50, 50, 50),
            clamped("clipboard_limit", { store.clipboardLimit() }, Int.MIN_VALUE, 51, 999, 1001, Int.MAX_VALUE)
        )
        assertEquals(
            listOf(100, 100, 101, 700, 700),
            clamped("long_press_delay", { store.longPressDelay() }, -1, 100, 101, 700, 701)
        )
        assertEquals(
            listOf(3, 3, 5, 6, 6),
            clamped("expanded_grid_columns", { store.expandedGridColumns() }, 0, 3, 5, 6, 7)
        )
    }
}
