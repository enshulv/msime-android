package app.msime.android.keyboard

import app.msime.android.testing.assertMatchesGolden
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardLayoutsTest {
    private fun describe(key: KeyboardLayouts.Key) =
        "label=${key.label}|sub=${key.subLabel}|code=${key.code}|weight=${key.weight.toRawBits()}" +
            "|function=${key.function}|icon=${key.icon}"

    private fun describe(rows: List<List<KeyboardLayouts.Key>>) =
        rows.mapIndexed { r, row -> row.joinToString("") { "$r ${describe(it)}\n" } }.joinToString("")

    @Test
    fun tappingEitherSpaceKeyCountsAsSpace() {
        assertTrue(KeyboardLayouts.isSpaceTap("space", KeyboardLayouts.ACTION_TAP))
        assertTrue(KeyboardLayouts.isSpaceTap("nine:0", KeyboardLayouts.ACTION_TAP))
        assertFalse(KeyboardLayouts.isSpaceTap("nine:0", KeyboardLayouts.ACTION_SWIPE_UP))
        assertFalse(KeyboardLayouts.isSpaceTap("nine:2", KeyboardLayouts.ACTION_TAP))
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
