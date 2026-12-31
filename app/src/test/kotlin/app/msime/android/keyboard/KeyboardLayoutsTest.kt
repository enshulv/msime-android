package app.msime.android.keyboard

import app.msime.android.testing.assertMatchesGolden
import java.util.Locale
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutsTest {
    private fun describe(key: KeyboardLayouts.Key) =
        "label=${key.label}|sub=${key.subLabel}|code=${describe(key.action)}|weight=${key.weight.toRawBits()}" +
            "|function=${key.function}|icon=${key.icon}" +
            key.alternates.joinToString("") { "|alt=$it" }

    private fun describe(action: KeyAction) = when (action) {
        is KeyAction.Letter -> "letter:${action.char}"
        is KeyAction.Digit -> "nine:${action.digit}"
        is KeyAction.Group -> "group:${action.letters}"
        KeyAction.Separator -> "separator"
        is KeyAction.Punctuation -> "punct:${action.ascii}"
        is KeyAction.Zhuyin -> "zhuyin:${action.code}"
        is KeyAction.Kana -> "kana:${action.tap}${action.held}"
        is KeyAction.Literal -> "raw:${action.text}"
        is KeyAction.Code -> "code:${action.char}"
        is KeyAction.Direct -> "direct:${action.char}"
        is KeyAction.Swiped -> "swiped:${action.symbol}"
        is KeyAction.Tool -> "tool:${action.tool.id}"
        KeyAction.ModeLetters -> "mode-letters"
        KeyAction.Space -> "space"
        KeyAction.Delete -> "delete"
        KeyAction.Enter -> "enter"
        KeyAction.Shift -> "shift"
        KeyAction.Language -> "lang"
        KeyAction.Symbols -> "symbols"
        KeyAction.NumberPage -> "numbers"
        KeyAction.NumberGrid -> "number-grid"
        KeyAction.SymbolLock -> "symbol-lock"
        KeyAction.Retype -> "retype"
        KeyAction.PanelSearch -> "panel-search"
    }

    private fun describe(rows: List<List<KeyboardLayouts.Key>>) =
        rows.mapIndexed { r, row -> row.joinToString("") { "$r ${describe(it)}\n" } }.joinToString("")

    @Test
    fun qwertyMatchesGolden() = assertMatchesGolden("layout-qwerty", describe(KeyboardLayouts.qwerty()))

    @Test
    fun nineKeyMatchesGolden() = assertMatchesGolden("layout-nine-key", describe(KeyboardLayouts.nineKey()))

    @Test
    fun zhuyinMatchesGolden() = assertMatchesGolden("layout-zhuyin", describe(KeyboardLayouts.zhuyin()))

    @Test
    fun popupPresetsMatchGolden() {
        val labels = (' '..'~').map(Char::toString) + listOf("，", "。", "", "ab")
        val dump = labels.joinToString("") { label ->
            "$label => ${KeyboardLayouts.popupPreset(label)?.joinToString(" ") ?: "-"}\n"
        }
        assertMatchesGolden("popup-presets", dump)
    }

    @Test
    fun popupPresetFallbackUsesTheDefaultLocale() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale("tr", "TR"))
            assertNull(KeyboardLayouts.popupPreset("I"))
            assertArrayEquals(arrayOf("F"), KeyboardLayouts.popupPreset("f"))
        } finally {
            Locale.setDefault(previous)
        }
        assertNull(KeyboardLayouts.popupPreset(null))
    }

    @Test
    fun eachCallBuildsFreshKeys() {
        assertNotSame(KeyboardLayouts.qwerty()[0][0], KeyboardLayouts.qwerty()[0][0])
    }

    @Test
    fun actionNumbers() {
        assertEquals(
            listOf(0, 1, 2, 3, 4, 5),
            listOf(
                KeyboardLayouts.ACTION_TAP,
                KeyboardLayouts.ACTION_LONG_PRESS,
                KeyboardLayouts.ACTION_SWIPE_UP,
                KeyboardLayouts.ACTION_SWIPE_LEFT,
                KeyboardLayouts.ACTION_SWIPE_RIGHT,
                KeyboardLayouts.ACTION_SWIPE_DOWN
            )
        )
    }

    @Test
    fun tappingEitherSpaceKeyCountsAsSpace() {
        assertTrue(KeyboardLayouts.isSpaceTap(KeyAction.Space, KeyboardLayouts.ACTION_TAP))
        assertTrue(KeyboardLayouts.isSpaceTap(KeyAction.Digit('0'), KeyboardLayouts.ACTION_TAP))
        assertFalse(KeyboardLayouts.isSpaceTap(KeyAction.Digit('0'), KeyboardLayouts.ACTION_SWIPE_UP))
        assertFalse(KeyboardLayouts.isSpaceTap(KeyAction.Digit('2'), KeyboardLayouts.ACTION_TAP))
    }
}
