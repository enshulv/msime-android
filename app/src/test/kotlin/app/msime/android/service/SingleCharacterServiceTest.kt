package app.msime.android.service

import android.view.View
import app.msime.android.R
import app.msime.android.engine.pickedText
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SingleCharacterServiceTest {
    private fun ServiceHarness.grid() = rootView.findViewById<ExpandedCandidateView>(R.id.expanded_container)

    private fun ServiceHarness.listed() = engine.candidates().map { it.text }

    private fun String.isOneCharacter() = codePointCount(0, length) == 1

    private fun expandedLine(text: String): ServiceHarness {
        val keyboard = ServiceHarness()
        keyboard.type(text)
        keyboard.keys.onExpand()
        return keyboard
    }

    @Test
    fun theExpandedListStartsWithEverythingAndSwitchesToEveryCharacter() {
        val keyboard = expandedLine("yiding")
        assertEquals(false, keyboard.grid().singleCharacters)
        val everything = keyboard.listed()
        keyboard.grid().onSingleCharacters(true)
        assertEquals(true, keyboard.grid().singleCharacters)
        val characters = keyboard.listed()
        assertTrue(everything.containsAll(characters))
        assertEquals(everything.distinct(), everything)
        assertTrue(characters.all { it.isOneCharacter() })
        keyboard.grid().onSingleCharacters(false)
        assertEquals(everything, keyboard.listed())
    }

    @Test
    fun aPickMovesToTheNextSyllableAndStaysOnCharacters() {
        val keyboard = expandedLine("nihao")
        keyboard.grid().onSingleCharacters(true)
        val first = keyboard.listed()[1]
        keyboard.keys.onCandidateSelected(1)
        assertEquals(first, keyboard.engine.pickedText())
        assertEquals(true, keyboard.grid().singleCharacters)
        assertEquals("好", keyboard.listed().first())
        assertEquals(View.VISIBLE, keyboard.grid().visibility)
        keyboard.keys.onCandidateSelected(0)
        assertEquals(listOf(first + "好"), keyboard.committed)
    }

    @Test
    fun onlyTheExpandedListCarriesTheRestOfTheCharacters() {
        val keyboard = ServiceHarness()
        keyboard.type("yiding")
        val bar = keyboard.listed()
        keyboard.keys.onExpand()
        val expanded = keyboard.listed()
        assertTrue(expanded.size.toString(), expanded.size > bar.size)
        assertEquals(bar, expanded.take(bar.size))
        keyboard.keys.onClose()
        assertEquals(bar, keyboard.listed())
    }

    @Test
    fun deletingAfterPicksKeepsTheEarlierCharactersUntilThePinyinIsGone() {
        val keyboard = expandedLine("nihao")
        keyboard.grid().onSingleCharacters(true)
        val first = keyboard.listed()[1]
        keyboard.keys.onCandidateSelected(1)
        keyboard.keys.onClose()
        keyboard.press(KeyAction.Delete)
        assertEquals("", keyboard.engine.pickedText())
        keyboard.keys.onExpand()
        keyboard.grid().onSingleCharacters(true)
        keyboard.keys.onCandidateSelected(1)
        keyboard.type("n")
        keyboard.press(KeyAction.Delete)
        repeat(3) { keyboard.press(KeyAction.Delete) }
        assertEquals(first, keyboard.engine.pickedText())
        assertEquals("", keyboard.engine.raw())
        assertTrue(keyboard.engine.composing())
        keyboard.press(KeyAction.Space)
        assertEquals(listOf(first), keyboard.committed)
    }

    @Test
    fun closingGoesBackToEverything() {
        val keyboard = expandedLine("nihao")
        keyboard.grid().onSingleCharacters(true)
        keyboard.keys.onClose()
        assertEquals("你好", keyboard.listed().first())
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("你好"), keyboard.committed)
    }

    @Test
    fun theNextLineStartsWithEverything() {
        val keyboard = expandedLine("ni")
        keyboard.grid().onSingleCharacters(true)
        keyboard.keys.onCandidateSelected(0)
        keyboard.type("nihao")
        keyboard.keys.onExpand()
        assertEquals(false, keyboard.grid().singleCharacters)
        assertEquals("你好", keyboard.listed().first())
    }
}
