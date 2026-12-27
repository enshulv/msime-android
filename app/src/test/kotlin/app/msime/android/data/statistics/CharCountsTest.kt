package app.msime.android.data.statistics

import org.junit.Assert.assertEquals
import org.junit.Test

class CharCountsTest {
    private fun counts(text: String) = CharCounts.of(text).let {
        listOf(it.chinese, it.latin, it.digit, it.punctuation, it.other)
    }

    @Test
    fun theExamplesInTheSpecification() {
        assertEquals(listOf(2, 0, 0, 1, 0), counts("你好，"))
        assertEquals(listOf(2, 1, 1, 0, 0), counts("T恤 2件"))
        assertEquals(listOf(0, 0, 0, 2, 0), counts("（）"))
        assertEquals(listOf(0, 0, 0, 0, 3), counts("😀かな"))
    }

    @Test
    fun everyChineseRangeCountsAtBothEnds() {
        val edges = intArrayOf(
            0x3007, 0x3400, 0x4DBF, 0x4E00, 0x9FFF, 0xF900, 0xFAFF, 0x20000, 0x2FA1F, 0x30000, 0x323AF
        )
        for (codePoint in edges) {
            assertEquals("U+%X".format(codePoint), 1, CharCounts.of(String(Character.toChars(codePoint))).chinese)
        }
        for (codePoint in intArrayOf(0x3006, 0x33FF, 0x4DC0, 0xA000, 0x2FA20, 0x323B0)) {
            assertEquals("U+%X".format(codePoint), 0, CharCounts.of(String(Character.toChars(codePoint))).chinese)
        }
    }

    @Test
    fun fullWidthFormsAreLettersDigitsAndPunctuation() {
        assertEquals(listOf(0, 2, 2, 2, 0), counts("Ａé１٣！-"))
    }

    @Test
    fun spacesAndLineBreaksBelongToNoClass() {
        assertEquals(0, CharCounts.of(" \u3000\u00A0\t\r\n\u2028").total)
    }

    @Test
    fun symbolsBopomofoAndJoinersAreOther() {
        assertEquals(listOf(0, 0, 0, 0, 5), counts("+￥ㄅ\u200D\uFE0F"))
    }

    @Test
    fun countsAddUp() {
        assertEquals(CharCounts.of("中a1。+中"), CharCounts.of("中a1。+") + CharCounts.of("中"))
        assertEquals(6, CharCounts.of("中a1。+中").total)
    }
}
