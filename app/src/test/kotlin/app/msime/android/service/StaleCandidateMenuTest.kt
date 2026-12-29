package app.msime.android.service

import app.msime.android.keyboard.KeyPopup
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StaleCandidateMenuTest {
    private fun ServiceHarness.fixingTheSecondWord(): KeyPopup.MenuItem {
        val word = engine.candidates()[1].text
        val label = service.getString(app.msime.android.R.string.candidate_fix_first)
        return longPress.items(1, word).single { it.label == label }
    }

    private fun composing() = ServiceHarness().also { it.type("nihao") }

    @Test
    fun aMenuItemActsOnTheWordThatWasHeld() {
        val keyboard = composing()
        val word = keyboard.engine.candidates()[1].text

        keyboard.fixingTheSecondWord().action()

        assertEquals(word, keyboard.engine.candidates()[0].text)
    }

    @Test
    fun aMenuItemDoesNothingOnceAnotherWordStandsInItsPlace() {
        val keyboard = composing()
        val before = keyboard.engine.candidates().map { it.text }
        val item = keyboard.fixingTheSecondWord()
        repeat(5) { keyboard.press(app.msime.android.keyboard.KeyAction.Delete) }
        keyboard.type("men")

        item.action()

        repeat(3) { keyboard.press(app.msime.android.keyboard.KeyAction.Delete) }
        keyboard.type("nihao")
        assertEquals(before, keyboard.engine.candidates().map { it.text })
    }
}
