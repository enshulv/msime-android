package app.msime.android.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class PhraseLabelTest {
    @Test
    fun showsTheFirstLineAndMarksMore() {
        assertEquals("第一行↵", phraseLabel("第一行\n第二行"))
        assertEquals("name@example.com", phraseLabel("name@example.com"))
    }

    @Test
    fun cutsLongPhrasesByCodePoint() {
        assertEquals("啊".repeat(199), phraseLabel("啊".repeat(199)))
        assertEquals("啊".repeat(32) + "…", phraseLabel("啊".repeat(250)))
        assertEquals("𠮷".repeat(32) + "…", phraseLabel("𠮷".repeat(200)))
    }
}
