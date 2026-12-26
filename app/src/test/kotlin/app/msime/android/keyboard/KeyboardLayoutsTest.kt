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
        is KeyAction.Punctuation -> "punct:${action.ascii}"
        is KeyAction.Zhuyin -> "zhuyin:${action.code}"
        is KeyAction.Literal -> "raw:${action.text}"
        is KeyAction.Code -> "code:${action.char}"
        KeyAction.ModeLetters -> "mode-letters"
        KeyAction.Space -> "space"
        KeyAction.Delete -> "delete"
        KeyAction.Enter -> "enter"
        KeyAction.Shift -> "shift"
        KeyAction.Language -> "lang"
        KeyAction.Symbols -> "symbols"
    }

    private fun describe(rows: List<List<KeyboardLayouts.Key>>) =
        rows.mapIndexed { r, row -> row.joinToString("") { "$r ${describe(it)}\n" } }.joinToString("")

    @Test
    fun tappingEitherSpaceKeyCountsAsSpace() {
        assertTrue(KeyboardLayouts.isSpaceTap(KeyAction.Space, KeyboardLayouts.ACTION_TAP))
        assertTrue(KeyboardLayouts.isSpaceTap(KeyAction.Digit('0'), KeyboardLayouts.ACTION_TAP))
        assertFalse(KeyboardLayouts.isSpaceTap(KeyAction.Digit('0'), KeyboardLayouts.ACTION_SWIPE_UP))
        assertFalse(KeyboardLayouts.isSpaceTap(KeyAction.Digit('2'), KeyboardLayouts.ACTION_TAP))
    }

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
}
