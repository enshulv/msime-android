package app.msime.android.service

import app.msime.android.ime.CandidateLongPress
import app.msime.android.keyboard.KeyPopup
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StaleCandidateMenuTest {
    private fun ServiceHarness.firstCharacterOfTheFirstWord(): KeyPopup.MenuItem {
        val held = service.javaClass.getDeclaredField("longPress")
            .also { it.isAccessible = true }
            .get(service) as CandidateLongPress
        val word = engine.candidates().first().text
        val label = service.getString(app.msime.android.R.string.candidate_first_character)
        return held.items(0, word).single { it.label == label }
    }

    private fun composing(): ServiceHarness {
        settingsPreferences().edit().putBoolean(SettingKeys.InputWordToCharacter.STORAGE, true).commit()
        return ServiceHarness().also { it.type("nihao") }
    }

    @Test
    fun aMenuItemActsOnTheWordThatWasHeld() {
        val keyboard = composing()
        val item = keyboard.firstCharacterOfTheFirstWord()

        item.action()

        assertEquals("你", keyboard.screen)
    }

    @Test
    fun aMenuItemDoesNothingOnceAnotherWordStandsInItsPlace() {
        val keyboard = composing()
        val item = keyboard.firstCharacterOfTheFirstWord()
        repeat(3) { keyboard.press(app.msime.android.keyboard.KeyAction.Delete) }
        keyboard.type("men")
        val shown = keyboard.screen

        item.action()

        assertEquals(shown, keyboard.screen)
    }
}
