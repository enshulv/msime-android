package app.msime.android.services.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlossTest {
    private fun shown(gloss: String, showPos: Boolean = true, single: Boolean = false, local: Boolean = true) =
        Gloss.display(gloss, showPos, single, local)

    @Test
    fun displayFollowsTheSpecTable() {
        assertEquals("n. apple; n. fellow", shown("n. apple; n. fellow"))
        assertEquals("apple; fellow", shown("n. apple; n. fellow", showPos = false))
        assertEquals("v. teach", shown("v. teach, instruct; n. lesson", single = true))
        assertEquals("Well, I see", shown("Well, I see", single = true, local = false))
    }

    @Test
    fun fullWidthSeparatorsAndProperNounTagsAreUnderstood() {
        assertEquals("Paris；city", shown("proper n. Paris；n. city", showPos = false))
        assertEquals("n. 苹果", shown("n. 苹果；n. 家伙", single = true))
    }

    @Test
    fun theCommaThatEndsASingleSenseIsTheFirstOutsideBrackets() {
        assertEquals("set (of tools, etc.)", shown("set (of tools, etc.), kit", single = true))
    }

    @Test
    fun aSenseThatIsOnlyABracketedNoteIsNotOfferedAsATranslation() {
        assertEquals(emptyList<String>(), Gloss.senses("aux. (completed action)"))
        assertEquals(listOf("what"), Gloss.senses("aux. (question particle); what"))
        assertEquals(listOf("（计量）piece"), Gloss.senses("（计量）piece"))
    }

    @Test
    fun suffixTagsAreTagsToo() {
        assertEquals(listOf("-like"), Gloss.senses("suf. -like"))
        assertEquals("-like", shown("suf. -like", showPos = false))
    }

    @Test
    fun wordsThatLookLikeATagAreKept() {
        assertEquals("St. Louis", shown("St. Louis", showPos = false))
    }

    @Test
    fun committedSensesNeverCarryTags() {
        assertEquals(listOf("silver medal"), Gloss.senses("n. silver medal"))
        assertEquals(listOf("a", "b"), Gloss.senses("n. a; n. b"))
        assertEquals(listOf("teach, instruct", "lesson"), Gloss.senses("v. teach, instruct；n. lesson"))
        assertEquals(listOf("a"), Gloss.senses("n. a; v. a; "))
        assertEquals(emptyList<String>(), Gloss.senses("  "))
    }

    @Test
    fun phoneticWordsAreTheHeadOfTheFirstSense() {
        assertEquals("apple", Gloss.phoneticWords("n. Apple (fruit); n. x"))
        assertEquals("ice cream", Gloss.phoneticWords("ice cream, gelato"))
        assertEquals("a moment ago", Gloss.phoneticWords("a moment ago, please come"))
        assertEquals("o'clock", Gloss.phoneticWords("o'clock"))
        assertNull(Gloss.phoneticWords("a moment ago now"))
        assertNull(Gloss.phoneticWords("苹果"))
    }
}
