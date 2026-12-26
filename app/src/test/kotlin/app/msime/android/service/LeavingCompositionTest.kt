/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.enterMode
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LeavingCompositionTest {
    private fun ServiceHarness.key(code: Int, meta: Int = 0) {
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta))
        service.onKeyUp(code, KeyEvent(0, 0, KeyEvent.ACTION_UP, code, 0, meta))
    }

    private fun ServiceHarness.toJapanese() {
        settingsPreferences().edit().putBoolean("keybindings.toggle_japanese_ctrl_shift_r", true).commit()
        key(KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
    }

    private fun chooseInt(key: String, value: Int) {
        settingsPreferences().edit().putInt(key, value).commit()
    }

    @Test
    fun switchingLanguageLeavesTheTypedPinyinLettersInTheField() {
        val harness = ServiceHarness()
        harness.type("nihao")
        harness.press(KeyAction.Language)
        assertEquals("nihao", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun theHardwareLanguageShortcutLeavesTheSameLetters() {
        val harness = ServiceHarness()
        harness.type("nihao")
        harness.toJapanese()
        assertEquals("nihao", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun switchingAwayFromJapaneseLeavesTheKanaInTheField() {
        val harness = ServiceHarness()
        harness.toJapanese()
        harness.type("ka")
        harness.press(KeyAction.Language)
        assertEquals("か", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun switchingLanguageOnNineKeysLeavesTheReadingInTheField() {
        chooseInt("keyboard_type", SettingsStore.KEYBOARD_9)
        val harness = ServiceHarness()
        harness.press(KeyAction.Digit('6'))
        harness.press(KeyAction.Language)
        assertEquals("n", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun switchingLanguageInZhuyinLeavesTheWordInTheField() {
        chooseInt("chinese_scheme", ChineseScheme.ZHUYIN.stored)
        val harness = ServiceHarness()
        "su3".forEach { harness.press(KeyAction.Zhuyin(it)) }
        harness.press(KeyAction.Language)
        assertEquals("你", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun aHardwareKeyLeftToTheAppTakesAnUnfinishedSyllableOutOfTheField() {
        chooseInt("chinese_scheme", ChineseScheme.ZHUYIN.stored)
        val harness = ServiceHarness()
        harness.press(KeyAction.Zhuyin('s'))
        harness.key(KeyEvent.KEYCODE_A, KeyEvent.META_SHIFT_ON)
        assertEquals("", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun theBackKeyLeavesThePinyinToTheSystemThatHidesTheKeyboard() {
        val harness = ServiceHarness()
        harness.type("nihao")
        harness.key(KeyEvent.KEYCODE_BACK)
        assertTrue(harness.engine.composing())
        harness.service.onFinishInputView(false)
        assertEquals("nihao", harness.screen)
    }

    @Test
    fun forwardDeletingTheLastKanaTakesItOutOfTheField() {
        val harness = ServiceHarness()
        harness.toJapanese()
        harness.type("a")
        harness.key(KeyEvent.KEYCODE_DPAD_LEFT)
        harness.key(KeyEvent.KEYCODE_FORWARD_DEL)
        assertFalse(harness.engine.composing())
        assertEquals("", harness.screen)
    }

    @Test
    fun aZhuyinUserOnNineKeysTypesPinyinOnAHardwareKeyboard() {
        chooseInt("chinese_scheme", ChineseScheme.ZHUYIN.stored)
        chooseInt("keyboard_type", SettingsStore.KEYBOARD_9)
        val harness = ServiceHarness()
        listOf(KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_SPACE).forEach { harness.key(it) }
        assertEquals(listOf("你"), harness.committed)
    }

    @Test
    fun aZhuyinUserInEnglishIsNotInZhuyin() {
        chooseInt("chinese_scheme", ChineseScheme.ZHUYIN.stored)
        val harness = ServiceHarness()
        harness.press(KeyAction.Language)
        assertEquals(MsimeEngine.MODE_ENGLISH, harness.languageMode)
        harness.type("ab")
        assertEquals("ab", harness.screen)
    }

    private fun ServiceHarness.composeEnglish() {
        press(KeyAction.Language)
        assertEquals(MsimeEngine.MODE_ENGLISH, languageMode)
        type("ok")
        assertEquals("ok", engine.raw())
        assertEquals("ok", screen)
    }

    private fun ServiceHarness.assertLeftEnglishWith(expected: String) {
        assertEquals(MsimeEngine.MODE_CHINESE, languageMode)
        assertEquals(expected, screen)
        assertFalse(engine.composing())
    }

    @Test
    fun theLanguageKeyLeavesTheTypedEnglishLettersInTheField() {
        val harness = ServiceHarness()
        harness.composeEnglish()
        harness.press(KeyAction.Language)
        harness.assertLeftEnglishWith("ok")
    }

    @Test
    fun theLanguageMenuLeavesTheTypedEnglishLettersInTheField() {
        val harness = ServiceHarness()
        harness.composeEnglish()
        harness.press(KeyAction.Language, KeyboardLayouts.ACTION_LONG_PRESS)
        harness.choose(application.getString(R.string.language_chinese))
        harness.assertLeftEnglishWith("ok")
    }

    @Test
    fun theHardwareShiftTapLeavesTheTypedEnglishLettersInTheField() {
        val harness = ServiceHarness()
        harness.composeEnglish()
        harness.key(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.META_SHIFT_ON)
        harness.assertLeftEnglishWith("ok")
    }

    @Test
    fun switchingLanguageInAQuickModeLeavesNothingBehind() {
        val harness = ServiceHarness()
        assertTrue(harness.engine.enterMode('Y'))
        harness.type("ok")
        harness.press(KeyAction.Language)
        assertEquals("", harness.screen)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun hidingTheKeyboardOrRotatingKeepsTheTypedEnglishLetters() {
        val harness = ServiceHarness()
        harness.composeEnglish()
        harness.service.onFinishInputView(false)
        harness.service.onStartInputView(EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }, false)
        assertEquals("ok", harness.screen)
    }

    @Test
    fun leavingTheFieldKeepsTheTypedEnglishLetters() {
        val harness = ServiceHarness()
        harness.composeEnglish()
        harness.service.onFinishInputView(true)
        harness.service.onFinishInput()
        assertEquals("ok", harness.screen)
    }
}
