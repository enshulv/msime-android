/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.editor.Editors
import app.msime.android.engine.pickedText
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PickedWordsServiceTest {
    private val field = Editors.direct()

    private fun ServiceHarness.pick(text: String) {
        val index = engine.candidates().indexOfFirst { it.text == text }
        assertTrue(text, index >= 0)
        input.select(index)
    }

    private fun holding(): ServiceHarness {
        val harness = ServiceHarness(field)
        harness.type("nihaoshijie")
        harness.pick("你好")
        return harness
    }

    private fun ServiceHarness.restart() {
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        service.onStartInput(info, true)
        service.onStartInputView(info, true)
    }

    private fun spelled(shown: String) = shown.filterNot { it == ' ' || it == '\'' }

    private fun assertLeftWith(harness: ServiceHarness, expected: String) {
        assertEquals(expected, harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun aPartialPickStaysInTheFieldUntilTheLineIsFinished() {
        val harness = holding()
        assertEquals(emptyList<String>(), harness.committed)
        assertTrue(harness.screen, harness.screen.startsWith("你好 "))
        assertEquals("你好shijie", spelled(harness.screen))
        harness.pick("世界")
        assertEquals(listOf("你好世界"), harness.committed)
        assertLeftWith(harness, "你好世界")
    }

    @Test
    fun deleteReturnsThePickBeforeItTouchesTheLetters() {
        val harness = ServiceHarness(field)
        harness.type("nihaoshijie")
        val typed = harness.screen
        harness.pick("你好")
        harness.press(KeyAction.Delete)
        assertEquals("", harness.engine.pickedText())
        assertEquals(typed, harness.screen)
    }

    @Test
    fun enterWritesThePickAndTheLettersAndStaysInTheField() {
        val harness = holding()
        harness.edits.clear()
        harness.press(KeyAction.Enter)
        assertLeftWith(harness, "你好shijie")
        assertFalse(harness.edits.toString(), harness.edits.any { it.startsWith("key ") })
    }

    @Test
    fun switchingLanguageKeepsThePick() {
        val harness = holding()
        harness.press(KeyAction.Language)
        assertLeftWith(harness, "你好shijie")
    }

    @Test
    fun hidingTheKeyboardKeepsThePick() {
        val harness = holding()
        harness.service.onFinishInputView(false)
        assertLeftWith(harness, "你好shijie")
    }

    @Test
    fun discardingSpellingOnBlurStillKeepsThePick() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputDiscardSpellingOnBlur.STORAGE, true).commit()
        val harness = holding()
        harness.service.onFinishInputView(false)
        assertLeftWith(harness, "你好")
    }

    @Test
    fun swipingDeleteClearsThePickWithTheSpelling() {
        val harness = holding()
        harness.press(KeyAction.Delete, KeyboardLayouts.ACTION_SWIPE_LEFT)
        assertLeftWith(harness, "")
        assertEquals("", harness.engine.pickedText())
    }

    @Test
    fun theEscapeKeyKeepsThePick() {
        val harness = holding()
        harness.service.onKeyDown(KeyEvent.KEYCODE_ESCAPE, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE))
        assertLeftWith(harness, "你好")
    }

    @Test
    fun anAppThatEmptiesTheFieldToSendItGetsNothingWrittenBack() {
        val harness = holding()
        field.replace("")
        harness.reportCursor()
        assertLeftWith(harness, "")
        assertEquals("", harness.engine.pickedText())
    }

    @Test
    fun restartingInputKeepsThePickOnce() {
        val harness = holding()
        harness.restart()
        assertLeftWith(harness, "你好shijie")
    }

    @Test
    fun anAppThatRemovesOnlyTheCompositionGetsThePickBack() {
        field.replace("前")
        val harness = holding()
        field.replace("前")
        harness.reportCursor()
        assertLeftWith(harness, "前你好")
    }

    @Test
    fun anAppThatPutsOtherTextInTheFieldGetsNothingAddedToIt() {
        val harness = holding()
        field.replace("北京天气")
        harness.reportCursor()
        assertLeftWith(harness, "北京天气")
    }

    @Test
    fun aMarkFinishesTheWholeLine() {
        val harness = holding()
        harness.press(KeyAction.Punctuation(','))
        assertLeftWith(harness, "你好世界，")
    }

    @Test
    fun spaceTakesTheFirstWordsForTheRest() {
        val harness = holding()
        harness.press(KeyAction.Space)
        assertLeftWith(harness, "你好世界")
    }
}
