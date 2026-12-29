package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridColumnTest {
    private fun column(
        nine: Boolean = true,
        chinese: Boolean = true,
        composing: Boolean = false,
        helpcode: Boolean = false,
        choices: List<String> = emptyList()
    ) = GridColumn.of(nine, chinese, composing, helpcode) { choices }

    @Test
    fun anIdleNineKeyColumnOffersPunctuation() {
        assertEquals("，", column().items.first())
    }

    @Test
    fun composingListsTheReadingsOfTheEngine() {
        assertEquals(listOf("ni", "mi"), column(composing = true, choices = listOf("ni", "mi")).items)
        assertTrue(column(composing = true).shown)
    }

    @Test
    fun theColumnListsSyllablesOnlyAndKeepsTheirPlacesInTheEngineList() {
        val content = column(composing = true, choices = listOf("wo", "yo", "W", "X", "9", "w"))
        assertEquals(listOf("wo", "yo", "w"), content.items)
        assertEquals(listOf(0, 1, 5), content.picks)
    }

    @Test
    fun pickedSyllablesStayUnderlinedUntilDeletingReachesThem() {
        assertEquals(6, lockedReading(listOf("wo", "men"), "wo'men'ming'tian").end)
        assertEquals(2, lockedReading(listOf("wo", "men"), "wo'me").end)
        assertEquals(3, lockedReading(listOf("wo", "men"), "men ming").end)
        assertEquals(0, lockedReading(listOf("wo"), "w").end)
    }

    @Test
    fun englishKeepsTheNineKeyColumnWithEnglishMarks() {
        assertEquals(listOf(",", ".", "?", "!", ":", "'"), column(chinese = false).items)
        assertTrue(column(chinese = false).shown)
        assertFalse(column(nine = false, chinese = false).shown)
    }

    @Test
    fun letterGroupKeyboardsShowTheColumnOnlyForHelpcodeCombinations() {
        assertFalse(column(nine = false, composing = true, choices = listOf("ni")).shown)
        assertTrue(column(nine = false, composing = true, helpcode = true, choices = listOf("AE")).shown)
        assertFalse(column(nine = false, composing = true, helpcode = true).shown)
    }
}
