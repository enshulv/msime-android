/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnglishServiceTest {
    private fun english() = ServiceHarness().also { it.press(KeyAction.Language) }

    @Test
    fun spaceCommitsTheTypedLettersWithASpace() {
        val keyboard = english()
        keyboard.type("hel")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("hel "), keyboard.committed)
    }

    @Test
    fun punctuationFollowsTheTypedLettersWithoutASpace() {
        val keyboard = english()
        keyboard.type("hello")
        keyboard.press(KeyAction.Punctuation(','))
        assertEquals(listOf("hello,"), keyboard.committed)
    }

    @Test
    fun aMarkAfterMovingTheHighlightFollowsThatWordWithoutASpace() {
        val keyboard = english()
        keyboard.type("hel")
        val held = keyboard.engine.candidates().indexOfFirst { it.text == "held" }

        keyboard.input.hardwarePunctuation(',', false, held)

        assertEquals("held,", keyboard.committed.joinToString(""))
    }

    @Test
    fun aLiteralMarkAfterMovingTheHighlightFollowsThatWordWithoutASpace() {
        val keyboard = english()
        keyboard.type("hel")
        val held = keyboard.engine.candidates().indexOfFirst { it.text == "held" }

        keyboard.input.hardwarePunctuation('.', true, held)

        assertEquals("held.", keyboard.committed.joinToString(""))
    }

    @Test
    fun enterCommitsTheTypedLettersWithoutASpaceAndRemembersTheWord() {
        val keyboard = english()
        keyboard.type("Msime")
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf("Msime"), keyboard.committed)
        keyboard.type("msim")
        assertTrue(keyboard.engine.candidates().any { it.text == "Msime" })
    }

    @Test
    fun aSpaceAfterAContractionReachesTheEditor() {
        val keyboard = english()
        keyboard.type("don")
        keyboard.press(KeyAction.Literal("'"))
        keyboard.type("t")
        keyboard.press(KeyAction.Space)
        assertEquals("don't ", keyboard.committed.joinToString(""))
    }

    @Test
    fun aSpaceAfterATrailingApostropheReachesTheEditor() {
        val keyboard = english()
        keyboard.type("dogs")
        keyboard.press(KeyAction.Literal("'"))
        keyboard.press(KeyAction.Space)
        assertEquals("dogs' ", keyboard.committed.joinToString(""))
    }

    @Test
    fun aWordPickedInAnAddressFieldGetsNoSpace() {
        val variations = listOf(
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        )
        val keyboard = english()
        for (variation in variations) {
            keyboard.enterField(InputType.TYPE_CLASS_TEXT or variation)
            keyboard.type("hel")
            keyboard.press(KeyAction.Space)
            assertEquals("hel", keyboard.committed.last())
        }
        keyboard.enterField(InputType.TYPE_CLASS_TEXT)
        keyboard.type("hel")
        keyboard.press(KeyAction.Space)
        assertEquals("hel ", keyboard.committed.last())
    }

    @Test
    fun theSpaceSettingTurnsTheAddedSpaceOff() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputEnglishCommitWithSpace.STORAGE, false).commit()
        val keyboard = english()
        keyboard.type("hel")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("hel"), keyboard.committed)
    }

    @Test
    fun theLearnOnEnterSettingKeepsANewWordOut() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputEnterLearnsEnglishWord.STORAGE, false).commit()
        val keyboard = english()
        keyboard.type("Qzmsime")
        keyboard.press(KeyAction.Enter)
        keyboard.type("qzmsim")
        assertFalse(keyboard.engine.candidates().any { it.text == "Qzmsime" })
    }

    @Test
    fun enterInAFieldThatMustNotLearnCommitsTheLettersAndKeepsThemOut() {
        val keyboard = english()
        keyboard.enterField(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        keyboard.type("Qzhidden")
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf("Qzhidden"), keyboard.committed)
        keyboard.type("qzhidde")
        assertFalse(keyboard.engine.candidates().any { it.text == "Qzhidden" })
    }

    @Test
    fun enterAfterAnEnglishWordStillReachesTheEditor() {
        val keyboard = english()
        keyboard.type("hel")
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf("hel"), keyboard.committed)
        assertTrue("key ${KeyEvent.KEYCODE_ENTER}" in keyboard.edits)
    }
}
