/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val URI = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
private const val EMAIL = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
private const val WEB_EMAIL = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS

@RunWith(RobolectricTestRunner::class)
class AddressFieldSpellingTest {
    private fun assertKeepsLetters(type: Int, key: KeyAction, symbol: String) {
        val keyboard = ServiceHarness(type)
        keyboard.type("www")
        keyboard.press(key)
        assertEquals(listOf("www", symbol), keyboard.committed)
        assertFalse(keyboard.engine.composing())
    }

    @Test
    fun aFullStopAfterLettersKeepsThemInAWebAddress() = assertKeepsLetters(URI, KeyAction.Punctuation('.'), ".")

    @Test
    fun aFullStopAfterLettersKeepsThemInAMailAddress() = assertKeepsLetters(EMAIL, KeyAction.Punctuation('.'), ".")

    @Test
    fun theOtherAddressSymbolsKeepTheLettersToo() {
        listOf("@", "/", ":", "-", "_", "1").forEach {
            assertKeepsLetters(WEB_EMAIL, KeyAction.Literal(it), it)
        }
    }

    @Test
    fun aDigitInAWebAddressStillChoosesTheWordFirst() {
        val keyboard = ServiceHarness(URI)
        keyboard.type("gaokao")
        keyboard.press(KeyAction.Literal("2"))
        assertEquals("高考2", keyboard.committed.joinToString(""))
    }

    @Test
    fun nineKeysSpellTheReadingBeforeAnAddressSymbol() {
        settingsPreferences().edit().putInt("keyboard_type", SettingsStore.KEYBOARD_9).commit()
        val keyboard = ServiceHarness(EMAIL)
        keyboard.press(KeyAction.Digit('6'))
        keyboard.press(KeyAction.Digit('4'))
        keyboard.press(KeyAction.Punctuation('.'))
        assertEquals(listOf("ni", "."), keyboard.committed)
    }

    @Test
    fun fullWidthDoesNotWidenTheLettersOfAnAddress() {
        settingsPreferences().edit().putBoolean("opt_full_width", true).commit()
        assertKeepsLetters(URI, KeyAction.Punctuation('.'), ".")
    }

    @Test
    fun aSymbolPickedFromThePanelKeepsTheLetters() {
        val keyboard = ServiceHarness(URI)
        keyboard.type("www")
        keyboard.input.picked("/")
        assertEquals(listOf("www", "/"), keyboard.committed)
    }

    private fun ServiceHarness.hardwareKey(code: Int) =
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, 0))

    @Test
    fun aHardwareFullStopAndMinusAreSymbolsInAWebAddress() {
        listOf(KeyEvent.KEYCODE_PERIOD to ".", KeyEvent.KEYCODE_MINUS to "-").forEach { (code, symbol) ->
            val keyboard = ServiceHarness(URI)
            keyboard.type("www")
            keyboard.hardwareKey(code)
            assertEquals(listOf("www", symbol), keyboard.committed)
        }
    }

    @Test
    fun aHardwareDigitAfterLettersIsTypedInAMailAddress() {
        val keyboard = ServiceHarness(EMAIL)
        keyboard.type("zhangsan")
        keyboard.hardwareKey(KeyEvent.KEYCODE_2)
        assertEquals(listOf("zhangsan", "2"), keyboard.committed)
    }

    @Test
    fun aHardwareDigitStillChoosesInAWebAddress() {
        val keyboard = ServiceHarness(URI)
        keyboard.type("gaokao")
        keyboard.hardwareKey(KeyEvent.KEYCODE_1)
        assertEquals(listOf("高考"), keyboard.committed)
    }

    @Test
    fun aWholeAddressIsTypedAsSpelled() {
        val keyboard = ServiceHarness(EMAIL)
        keyboard.type("zhangsan")
        keyboard.press(KeyAction.Punctuation('.'))
        keyboard.type("work")
        keyboard.press(KeyAction.Literal("@"))
        assertEquals("zhangsan.work@", keyboard.committed.joinToString(""))
    }

    @Test
    fun spaceStillChoosesChineseInAnAddressField() {
        val keyboard = ServiceHarness(URI)
        keyboard.type("nihao")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("你好"), keyboard.committed)
    }

    @Test
    fun otherFieldsStillChooseTheCandidate() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Punctuation('.'))
        assertEquals("你好。", keyboard.committed.joinToString(""))
    }
}
