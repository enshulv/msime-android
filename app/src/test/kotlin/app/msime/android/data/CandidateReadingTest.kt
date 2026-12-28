package app.msime.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateReadingTest {
    @Test
    fun aSpelledReadingIsOneAndEveryOtherNoteIsNot() {
        val notes = listOf("nihao", "lv", "(AB)", "五笔", "〔Trigram〕", "Jev", "☁️", "平假名", "🕒时间", "")

        assertEquals(listOf("nihao", "lv"), notes.filter { isSpelledReading(it, "quanpin") })
    }

    @Test
    fun theReadingOfACharacterFoundByItsPartsIsKept() {
        assertEquals(false, isSpelledReading("mu", "radical"))
    }
}
