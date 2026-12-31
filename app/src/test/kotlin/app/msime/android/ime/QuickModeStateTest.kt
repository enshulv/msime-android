package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickModeStateTest {
    private fun QuickModeState.of(preedit: String) = keyboard(preedit.firstOrNull()?.uppercaseChar(), preedit)

    @Test
    fun dateTimeStartsOnDigitsUntilLettersAreAskedForOrTyped() {
        val state = QuickModeState()
        assertEquals(ModeKeyboard.DATE_TIME, state.of("T"))
        assertEquals(ModeKeyboard.DATE_TIME, state.of("T12/"))
        state.showLetters()
        assertEquals(ModeKeyboard.LETTERS, state.of("T"))
        assertNull(state.of(""))
        assertEquals(ModeKeyboard.DATE_TIME, state.of("T"))
        assertEquals(ModeKeyboard.LETTERS, state.of("Trq"))
    }

    @Test
    fun numbersKeyboardOnlyWhenVCameFromTheMenu() {
        val state = QuickModeState()
        assertNull(state.of("V"))
        state.enteredFromMenu('V')
        assertEquals(ModeKeyboard.NUMBERS, state.of("V"))
        assertEquals(ModeKeyboard.NUMBERS, state.of("V12"))
        assertNull(state.of(""))
        assertNull(state.of("V"))
    }

    @Test
    fun letterModesUseTheLetterKeyboard() {
        val state = QuickModeState()
        for (preedit in listOf("K", "Uri", "Exl", "Mhx", "Sxl", "Jnu", "Yhe", "Rka")) {
            assertEquals(preedit, ModeKeyboard.LETTERS, state.of(preedit))
        }
    }

    @Test
    fun swipedHintsBecomeCodeOnlyInNumberModes() {
        assertEquals('1', QuickModeState.codeFor('V', "1"))
        assertEquals(':', QuickModeState.codeFor('T', ":"))
        assertEquals('.', QuickModeState.codeFor('V', "\\"))
        assertNull(QuickModeState.codeFor('E', "1"))
        assertNull(QuickModeState.codeFor('V', "#"))
        assertNull(QuickModeState.codeFor(null, "1"))
        assertNull(QuickModeState.codeFor('V', ""))
    }
}
