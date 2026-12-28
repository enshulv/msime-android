package app.msime.android.service

import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.HomeHints
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SwipeHintServiceTest {
    private val application get() = RuntimeEnvironment.getApplication()

    @Test
    fun aSymbolSwipedOnALetterRetiresTheHintAndOrdinaryTypingDoesNot() {
        val keyboard = ServiceHarness()

        keyboard.type("ni")
        keyboard.press(KeyAction.Space)
        assertTrue(HomeHints(application).showsSwipeHint())

        val letter = KeyboardLayouts.Key("q", KeyAction.Letter('q'))
        keyboard.press(KeyAction.Swiped(letter, KeyboardLayouts.ACTION_SWIPE_DOWN, "1"))

        assertFalse(HomeHints(application).showsSwipeHint())
    }
}
