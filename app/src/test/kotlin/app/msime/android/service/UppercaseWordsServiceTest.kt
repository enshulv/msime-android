/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.data.GlyphFilter
import app.msime.android.engine.Departure
import app.msime.android.engine.activeMode
import app.msime.android.engine.enterMode
import app.msime.android.engine.leave
import app.msime.android.keyboard.KeyAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UppercaseWordsServiceTest {
    private val words = listOf(
        "Kate", "Key", "Kind", "Know", "Keep", "King",
        "Thanks", "The", "This", "Tom", "Today", "Time",
        "Us", "Ubuntu", "Up", "Use", "Under", "User",
        "Sorry", "Sure", "See", "Sam", "Some", "So",
        "Yes", "You", "Your", "Yeah", "Yet", "Yellow",
        "Right", "Run", "Read", "Red", "Really", "Room",
        "Vim", "Video", "Very", "View", "Voice", "Value",
        "Just", "Jack", "Job", "June", "Join", "Jenny"
    )

    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun ServiceHarness.typeShifted(word: String) {
        edits.clear()
        input.toggleShift()
        type(word.first().lowercaseChar() + word.drop(1))
    }

    private fun ServiceHarness.written() = committed.joinToString("").trim()

    private fun everyWordStaysAsTyped() {
        val keyboard = ServiceHarness()
        val wrong = mutableListOf<String>()
        fun expect(word: String, how: String, written: String) {
            if (keyboard.written() != written) wrong.add("$word $how ${keyboard.written()}")
        }
        for (word in words) {
            keyboard.typeShifted(word)
            assertNull(word, keyboard.engine.activeMode())
            assertEquals(word, keyboard.engine.candidates().first().text)
            keyboard.press(KeyAction.Space)
            expect(word, "space", word)

            keyboard.typeShifted(word)
            keyboard.press(KeyAction.Enter)
            expect(word, "enter", word)

            keyboard.typeShifted(word)
            keyboard.input.punctuation(',')
            expect(word, "comma", "$word，")
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun quanpinTouchKeyboardWritesUppercaseWordsAsTyped() = everyWordStaysAsTyped()

    @Test
    fun xiaoheTouchKeyboardWritesUppercaseWordsAsTyped() {
        settingsPreferences().edit().putInt("chinese_scheme", 1).putInt("shuangpin_scheme", 0).commit()
        everyWordStaysAsTyped()
    }

    @Test
    fun nineKeyNeverEntersAModeFromAnUppercaseLetter() {
        settingsPreferences().edit().putInt("keyboard_type", 1).commit()
        val keyboard = ServiceHarness()
        for (letter in "KTUSYRVJ") {
            keyboard.engine.leave(Departure.CANCELLED)
            keyboard.engine.inputLetter(letter)
            assertNull(letter.toString(), keyboard.engine.activeMode())
        }
    }

    private fun modeAfterShift(letter: Char, setting: String, on: Boolean, shuangpin: Boolean): Char? {
        settingsPreferences().edit()
            .putBoolean("opt_uppercase_literal", false)
            .putBoolean(setting, on)
            .putInt("chinese_scheme", if (shuangpin) 1 else 0)
            .commit()
        val keyboard = ServiceHarness()
        keyboard.typeShifted(letter.toString())
        return keyboard.engine.activeMode()
    }

    private fun switchRules(letter: Char, setting: String, shuangpin: Boolean = false) {
        assertEquals(letter, modeAfterShift(letter, setting, true, shuangpin))
        assertNull(modeAfterShift(letter, setting, false, shuangpin))
    }

    @Test
    fun theDateTimeSwitchDecidesT() = switchRules('T', "utility.date_time_mode")

    @Test
    fun theEmojiSwitchDecidesE() = switchRules('E', "utility.emoji_mode")

    @Test
    fun theKaomojiSwitchDecidesM() = switchRules('M', "utility.kaomoji_mode")

    @Test
    fun theRadicalSwitchDecidesU() = switchRules('U', "utility.radical_mode")

    @Test
    fun theSymbolSwitchDecidesS() = switchRules('S', "utility.symbol_mode")

    @Test
    fun theTemporaryEnglishSwitchDecidesY() = switchRules('Y', "utility.y_mode")

    @Test
    fun theSuperJianpinSwitchDecidesJ() = switchRules('J', "utility.jianpin_mode", shuangpin = true)

    private fun ServiceHarness.hardware(code: Int, meta: Int = 0) {
        service.onKeyDown(code, KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, code, 0, meta))
        service.onKeyUp(code, KeyEvent(0L, 0L, KeyEvent.ACTION_UP, code, 0, meta))
    }

    private fun ServiceHarness.hardwareWord(word: String) {
        edits.clear()
        word.forEach {
            val code = KeyEvent.keyCodeFromString("KEYCODE_" + it.uppercaseChar())
            hardware(code, if (it.isUpperCase()) KeyEvent.META_SHIFT_ON else 0)
        }
    }

    @Test
    fun aHardwareKeyboardWritesUppercaseWordsAsTyped() {
        val keyboard = ServiceHarness()
        val wrong = mutableListOf<String>()
        for (word in listOf("Yes", "US", "See", "Kate", "Run", "Vim")) {
            for (key in listOf(KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER)) {
                keyboard.hardwareWord(word)
                assertNull(word, keyboard.engine.activeMode())
                keyboard.hardware(key)
                if (keyboard.written() != word) wrong.add("$word ${keyboard.written()}")
            }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    @Test
    fun aHardwareShiftEntersTheModeOnceTheSettingIsOff() {
        settingsPreferences().edit().putBoolean("opt_uppercase_literal", false).commit()
        val keyboard = ServiceHarness()

        keyboard.hardwareWord("Yes")
        assertEquals('Y', keyboard.engine.activeMode())
        keyboard.hardware(KeyEvent.KEYCODE_SPACE)

        assertEquals("es", keyboard.written())
    }

    @Test
    fun anUppercaseLetterInsideACompositionStillPicksACandidateOfTheMode() {
        val keyboard = ServiceHarness()

        keyboard.hardwareWord("v")
        keyboard.hardware(KeyEvent.KEYCODE_1)
        keyboard.hardware(KeyEvent.KEYCODE_2)
        keyboard.hardwareWord("B")

        assertEquals("十二", keyboard.written())
    }

    @Test
    fun anUppercaseLetterInsideACompositionIsUnchanged() {
        val keyboard = ServiceHarness()

        keyboard.hardwareWord("niH")

        assertNull(keyboard.engine.activeMode())
        assertEquals("nih", keyboard.engine.raw())
    }

    @Test
    fun aModeFromTheMenuStillTakesItsFirstCandidateOnSpace() {
        val keyboard = ServiceHarness()
        keyboard.engine.enterMode('Y')
        keyboard.type("hel")

        keyboard.press(KeyAction.Space)

        assertEquals("hel", keyboard.written())
    }

    @Test
    fun anOperatorTheNumberModeCannotStartWithDoesNothing() {
        val keyboard = ServiceHarness()
        keyboard.engine.enterMode('V')

        "-+.".forEach { keyboard.input.code(it) }
        assertEquals(emptyList<String>(), keyboard.committed)

        "5-1".forEach { keyboard.input.code(it) }
        keyboard.press(KeyAction.Space)
        assertEquals("4", keyboard.written())
    }
}
