package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JisKanaTest {
    private val rows = listOf(2..13, 16..27, 30..40, 44..53)

    private fun typed(row: IntRange, shift: Boolean) =
        row.joinToString("") { (JisKana.key(it, shift) ?: JisKana.mark(it, shift) ?: '?').toString() }

    @Test
    fun theFourRowsFollowThePhysicalPositions() {
        val plain = listOf("ぬふあうえおやゆよわほへ", "たていすかんなにらせ゛゜", "ちとしはきくまのりれけ", "つさそひこみもねるめ")

        assertEquals(plain, rows.map { typed(it, false) })
        assertEquals("む", JisKana.key(43, false).toString())
    }

    @Test
    fun shiftGivesTheSmallKanaAndTheMarks() {
        val shifted = listOf("ぬふぁぅぇぉゃゅょをほへ", "たてぃすかんなにらせ゛[", "ちとしはきくまのりれけ", "っさそひこみも,./")

        assertEquals(shifted, rows.map { typed(it, true) })
        assertEquals(']', JisKana.mark(43, true))
        assertNull(JisKana.key(43, true))
    }

    @Test
    fun theTwoExtraKeysOfAJisKeyboardAreKana() {
        assertEquals('ろ', JisKana.key(89, false))
        assertEquals('ー', JisKana.key(124, true))
    }

    @Test
    fun otherKeysAreNotKana() {
        for (code in listOf(1, 14, 15, 28, 41, 57, 0)) {
            assertNull(JisKana.key(code, false))
            assertNull(JisKana.mark(code, false))
        }
    }
}
