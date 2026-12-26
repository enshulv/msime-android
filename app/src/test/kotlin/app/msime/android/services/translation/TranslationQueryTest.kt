package app.msime.android.services.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TranslationQueryTest {
    private fun query(text: String, source: String = "quanpin", japanese: Boolean = false) =
        translationQuery(VisibleCandidate(text, source), japanese) { it.replace("蘋", "苹") }

    private fun chinese(word: String) = TranslationQuery(word, Direction.FROM_CHINESE)

    private fun english(word: String) = TranslationQuery(word, Direction.FROM_ENGLISH)

    @Test
    fun anythingWithHanIsLookedUpByItsSimplifiedForm() {
        assertEquals(chinese("你好"), query("你好"))
        assertEquals(chinese("苹果"), query("蘋果", "sentence"))
        assertEquals(chinese("T恤"), query("T恤", "english"))
        assertEquals(chinese("〇一"), query("〇一"))
    }

    @Test
    fun latinCandidatesAreLookedUpInLowerCase() {
        assertEquals(english("apple"), query("Apple", "english"))
        assertEquals(english("ice-cream o'clock"), query("Ice-cream O'clock", "raw"))
    }

    @Test
    fun phrasesWithDigitsOrDotsAreStillLookedUp() {
        assertEquals(english("3-dimensional"), query("3-Dimensional", "english_phrase"))
        assertEquals(english("st. louis"), query("St. Louis", "english_phrase"))
    }

    @Test
    fun otherCandidatesHaveNoTranslation() {
        for (source in listOf("emoji", "kaomoji", "symbol", "datetime")) assertNull(source, query("今天", source))
        assertNull(query("123"))
        assertNull(query("- ' "))
        assertNull(query("abc1"))
        assertNull(query("café"))
        assertNull(query("かな"))
        assertNull(query("漢字", japanese = true))
        assertNull(query("apple", "english", japanese = true))
    }
}
