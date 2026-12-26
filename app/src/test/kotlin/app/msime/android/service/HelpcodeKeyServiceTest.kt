package app.msime.android.service

import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(ParameterizedRobolectricTestRunner::class)
@Config(sdk = [34])
class HelpcodeKeyServiceTest(
    private val symbol: Char,
    private val switches: Map<String, Boolean>,
    private val before: String,
    private val after: String,
    private val kept: String,
    private val dropped: String
) {
    @Test
    fun theKeyNarrowsTheCandidatesInsteadOfTypingPunctuation() {
        val editor = settingsPreferences().edit().putInt("chinese_scheme", 1).putInt("shuangpin_scheme", 0)
        switches.forEach { (key, on) -> editor.putBoolean(key, on) }
        editor.commit()
        val keyboard = ServiceHarness()
        fun shown() = keyboard.engine.candidates().map { it.text }
        keyboard.type(before)
        assertTrue(dropped in shown())

        keyboard.press(KeyAction.Punctuation(symbol))
        keyboard.type(after)

        assertEquals(before + symbol + after, keyboard.engine.raw())
        assertEquals(emptyList<String>(), keyboard.committed)
        assertTrue(kept in shown())
        assertFalse(dropped in shown())
    }

    companion object {
        private fun guided(trigger: String) = mapOf(
            "helpcode.shuangpin_helpcode" to true,
            "helpcode.shuangpin_helpcode_direct" to false,
            "helpcode.shuangpin_helpcode_trigger_$trigger" to true
        )

        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun cases() = listOf(
            arrayOf<Any>(';', guided("semicolon"), "aa", "ek", "阿", "啊"),
            arrayOf<Any>('`', guided("backtick"), "aa", "ek", "阿", "啊"),
            arrayOf<Any>('/', mapOf("helpcode.shuangpin_direct_helpcode" to true), "uiaa", "", "事", "是")
        )
    }
}
