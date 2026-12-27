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
    fun englishHasNoColumn() {
        assertFalse(column(chinese = false).shown)
    }

    @Test
    fun letterGroupKeyboardsShowTheColumnOnlyForHelpcodeCombinations() {
        assertFalse(column(nine = false, composing = true, choices = listOf("ni")).shown)
        assertTrue(column(nine = false, composing = true, helpcode = true, choices = listOf("AE")).shown)
        assertFalse(column(nine = false, composing = true, helpcode = true).shown)
    }
}
