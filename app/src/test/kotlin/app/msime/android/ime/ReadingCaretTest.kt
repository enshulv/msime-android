package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingCaretTest {
    @Test
    fun eachReadingLetterStandsForOneKey() {
        assertEquals(0, caretForReadingTap("ni'hao", 0, "64426"))
        assertEquals(2, caretForReadingTap("ni'hao", 2, "64426"))
        assertEquals(2, caretForReadingTap("ni'hao", 3, "64426"))
        assertEquals(5, caretForReadingTap("ni'hao", 6, "64426"))
    }

    @Test
    fun typedSeparatorsCountAsPositionsInTheCombination() {
        assertEquals(4, caretForReadingTap("ni'hao", 4, "64'426"))
    }

    @Test
    fun theHelpcodeTailAndShortReadingsStayInsideTheCombination() {
        assertEquals(2, caretForReadingTap("ni|E", 4, "64"))
        assertEquals(1, caretForReadingTap("n", 9, "64"))
    }

    @Test
    fun theCaretIsDrawnAfterTheLettersOfTheKeysBeforeIt() {
        assertEquals(0, readingOffsetForCaret("ni'hao", "64426", 0))
        assertEquals(2, readingOffsetForCaret("ni'hao", "64426", 2))
        assertEquals(4, readingOffsetForCaret("ni'hao", "64'426", 4))
        assertEquals(6, readingOffsetForCaret("ni'hao", "64426", 5))
    }
}
