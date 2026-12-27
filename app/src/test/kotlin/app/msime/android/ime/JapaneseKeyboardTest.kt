package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class JapaneseKeyboardTest {
    @Test
    fun japaneseAlwaysUsesTheRomajiKeys() {
        for (type in listOf(SettingsStore.KEYBOARD_26, 9)) {
            for (zhuyin in listOf(false, true)) {
                val layout = layoutFor(false, MsimeEngine.MODE_JAPANESE, type, zhuyin)

                assertSame(KeyboardLayout.ROMAJI, layout)
            }
        }
    }

    @Test
    fun otherModesKeepTheirLayout() {
        val chinese = MsimeEngine.MODE_CHINESE
        assertSame(KeyboardLayout.QWERTY, layoutFor(true, MsimeEngine.MODE_JAPANESE, 9, true))
        assertSame(KeyboardLayout.QWERTY, layoutFor(false, chinese, SettingsStore.KEYBOARD_26, false))
        assertSame(KeyboardLayout.ZHUYIN, layoutFor(false, chinese, SettingsStore.KEYBOARD_26, true))
        assertSame(KeyboardLayout.NINE_KEY, layoutFor(false, chinese, 9, false))
    }

    @Test
    fun theLongVowelKeyFollowsLAndHoldsTheApostrophe() {
        val middle = KeyboardLayout.ROMAJI.rows()[1]

        assertEquals(listOf("l", "ー"), middle.takeLast(2).map { it.label })
        assertEquals(KeyAction.Kana('-', '\''), middle.last().action)
    }

    private fun seek(start: Int, stops: List<Int>, target: Int): Int {
        var at = stops.indexOf(start)
        seekCaret(target, { stops[at] }) { delta ->
            val next = at + delta
            if (next in stops.indices) {
                at = next
                true
            } else {
                false
            }
        }
        return stops[at]
    }

    @Test
    fun aTapLandsOnTheNearestUnitBoundary() {
        val stops = listOf(0, 1, 3, 4)

        assertEquals(1, seek(4, stops, 1))
        assertEquals(3, seek(0, stops, 3))
        assertEquals(1, seek(4, stops, 2))
        assertEquals(3, seek(0, stops, 2))
        assertEquals(0, seek(4, stops, -5))
        assertEquals(4, seek(0, stops, 99))
    }

    @Test
    fun theBottomRowShowsTheJapaneseCommaAndFullStop() {
        val bottom = KeyboardLayout.ROMAJI.rows().last().filter { it.action is KeyAction.Punctuation }

        assertEquals(listOf("、", "。"), bottom.map { it.label })
        assertEquals(listOf(',', '.'), bottom.map { (it.action as KeyAction.Punctuation).ascii })
    }

    @Test
    fun theLanguageKeyAndTheSpaceBarNameTheLanguage() {
        val modes = listOf(MsimeEngine.MODE_CHINESE, MsimeEngine.MODE_JAPANESE, MsimeEngine.MODE_ENGLISH)

        assertEquals(listOf("中", "日", "En"), modes.map(::languageBadge))
        assertEquals(listOf("拼音", "日本語", "English"), modes.map(::spaceLabel))
    }

    @Test
    fun theJisSettingChoosesTheKanaKeyboard() {
        val settings = SettingsStore(FakeContext())
        val japanese = MsimeEngine.MODE_JAPANESE
        val keys = SettingsStore.KEYBOARD_26
        assertSame(KeyboardLayout.ROMAJI, layoutFor(false, japanese, keys, false, settings))

        settings.setInt("input.japanese_schema", 1)

        assertSame(KeyboardLayout.JIS, layoutFor(false, japanese, keys, false, settings))
        assertSame(KeyboardLayout.QWERTY, layoutFor(false, MsimeEngine.MODE_CHINESE, keys, false, settings))
        assertSame(KeyboardLayout.QWERTY, layoutFor(true, japanese, keys, false, settings))
    }

    @Test
    fun theJisKeyboardHasFourKanaRowsAboveTheFunctionKeys() {
        val rows = KeyboardLayout.JIS.rows()
        val kana = rows.dropLast(1).map { row ->
            row.filter { it.action is KeyAction.Kana }.joinToString("") { it.label }
        }

        assertEquals(listOf("ぬふあうえおやゆよわほへ", "たていすかんなにらせ゛゜", "ちとしはきくまのりれけむ", "つさそひこみもねるめ"), kana)
        assertEquals(5, rows.size)
        assertEquals(KeyAction.Kana('め', '・'), rows[3].dropLast(1).last().action)
        assertEquals(KeyAction.Shift, rows[3].first().action)
        assertEquals(KeyAction.Delete, rows[3].last().action)
    }
}
