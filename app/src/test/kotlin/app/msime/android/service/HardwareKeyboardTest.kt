/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.core.MsimeEngine
import app.msime.android.ime.HardwareController
import app.msime.android.ime.Stroke
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HardwareKeyboardTest {
    private fun ServiceHarness.key(code: Int): Boolean {
        val handled = service.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
        service.onKeyUp(code, KeyEvent(KeyEvent.ACTION_UP, code))
        return handled
    }

    private fun ServiceHarness.typeNihao() = listOf(
        KeyEvent.KEYCODE_N,
        KeyEvent.KEYCODE_I,
        KeyEvent.KEYCODE_H,
        KeyEvent.KEYCODE_A,
        KeyEvent.KEYCODE_O
    ).forEach { assertTrue(key(it)) }

    private fun ServiceHarness.open(app: String) {
        val info = EditorInfo().also {
            it.packageName = app
            it.inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        service.onStartInput(info, false)
    }

    private fun typeAfterPagingWithTab(tabTakesHelpcodes: Boolean): ServiceHarness {
        settingsPreferences().edit()
            .putBoolean("helpcode.quanpin_helpcode", true)
            .putBoolean("helpcode.paging_helpcode_tab", tabTakesHelpcodes)
            .commit()
        val harness = ServiceHarness()
        listOf(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_Y, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_N)
            .forEach { assertTrue(harness.key(it)) }
        return harness
    }

    @Test
    fun aLetterAfterPagingIsAHelpcodeOnceItsKeyGroupIsSwitchedOn() {
        val engine = typeAfterPagingWithTab(true).engine
        assertEquals("ayin", engine.raw())
        assertEquals("阿姨", engine.candidates().first().text)
    }

    @Test
    fun aLetterAfterPagingIsOrdinaryInputWhileTheSwitchIsOff() {
        val engine = typeAfterPagingWithTab(false).engine
        assertFalse(engine.candidates().first().text == "阿姨")
    }

    @Test
    fun hardwareLettersComposeAndSpaceCommits() {
        val harness = ServiceHarness()
        harness.typeNihao()
        assertEquals("ni hao", harness.edits.last().removePrefix("setComposingText "))
        assertTrue(harness.key(KeyEvent.KEYCODE_SPACE))
        assertEquals(listOf("你好"), harness.committed)
        assertFalse(harness.key(KeyEvent.KEYCODE_ENTER))
    }

    @Test
    fun theRawPreeditStyleShowsTheTypedLettersInTheEditor() {
        settingsPreferences().edit().putString("appearance.tsf_preedit_style", "raw").commit()
        val harness = ServiceHarness()
        harness.typeNihao()
        assertEquals("nihao", harness.edits.last().removePrefix("setComposingText "))
    }

    @Test
    fun aNineKeyLayoutStillTakesHardwareLetters() {
        settingsPreferences().edit().putInt("keyboard_type", 1).commit()
        val harness = ServiceHarness()
        harness.typeNihao()
        harness.key(KeyEvent.KEYCODE_SPACE)
        assertEquals(listOf("你好"), harness.committed)
        val plain = EditorInfo().also { it.inputType = android.text.InputType.TYPE_CLASS_TEXT }
        harness.service.onStartInputView(plain, false)
        harness.typeNihao()
        harness.key(KeyEvent.KEYCODE_SPACE)
        assertEquals(listOf("你好", "你好"), harness.committed)
    }

    @Test
    fun hardwareLettersSurviveATouchOnTheNineKeyKeyboard() {
        settingsPreferences().edit().putInt("keyboard_type", 1).commit()
        val harness = ServiceHarness()
        harness.typeNihao()
        harness.press(app.msime.android.keyboard.KeyAction.Space)
        assertEquals("nihao", harness.committed.first())
        assertTrue(harness.screen.startsWith("nihao"))
        assertFalse(harness.engine.composing())
    }

    @Test
    fun eachApplicationKeepsItsLanguage() {
        settingsPreferences().edit().putString("input.ime_mode_scope", "app").commit()
        val harness = ServiceHarness()
        harness.open("com.example.first")
        harness.press(app.msime.android.keyboard.KeyAction.Language)
        assertEquals(MsimeEngine.MODE_ENGLISH, harness.languageMode)
        harness.open("com.example.second")
        assertTrue(harness.key(KeyEvent.KEYCODE_N))
        assertEquals("n", harness.engine.raw())
        harness.open("com.example.first")
        assertEquals(MsimeEngine.MODE_ENGLISH, harness.languageMode)
    }

    @Test
    fun escapeInAListedApplicationSwitchesToEnglishAndStillReachesIt() {
        settingsPreferences().edit().putString("input.vim_mode_apps", "com.example.vim").commit()
        val harness = ServiceHarness()
        harness.open("com.example.vim")
        assertFalse(harness.key(KeyEvent.KEYCODE_ESCAPE))
        assertEquals(MsimeEngine.MODE_ENGLISH, harness.languageMode)
    }

    @Test
    fun aHardwareMarkFollowsAnEnglishWordWithoutASpace() {
        val harness = ServiceHarness()
        harness.press(app.msime.android.keyboard.KeyAction.Language)
        listOf(KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_L).forEach { assertTrue(harness.key(it)) }
        assertTrue(harness.key(KeyEvent.KEYCODE_SEMICOLON))
        assertEquals("hel;", harness.committed.joinToString(""))
    }

    @Test
    fun aSpaceAfterAHardwareApostropheReachesTheEditor() {
        val harness = ServiceHarness()
        harness.press(app.msime.android.keyboard.KeyAction.Language)
        listOf(KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_G, KeyEvent.KEYCODE_S)
            .forEach { assertTrue(harness.key(it)) }
        assertTrue(harness.key(KeyEvent.KEYCODE_APOSTROPHE))
        assertFalse(harness.key(KeyEvent.KEYCODE_SPACE))
        assertEquals("dogs'", harness.committed.joinToString(""))
        assertFalse(harness.engine.composing())
    }

    private fun Any.privately(name: String): Any? =
        javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)

    @Test
    fun aHardwareMarkTakesTheHighlightedEnglishWordWithoutASpace() {
        val harness = ServiceHarness()
        harness.press(app.msime.android.keyboard.KeyAction.Language)
        listOf(KeyEvent.KEYCODE_H, KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_L).forEach { assertTrue(harness.key(it)) }
        val second = harness.engine.candidates()[1].text
        assertTrue(harness.key(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertTrue(harness.key(KeyEvent.KEYCODE_SEMICOLON))
        assertEquals("$second;", harness.committed.joinToString(""))
    }

    @Test
    fun theNumberPadSlashAddsNoSpaceAfterAnEnglishWord() {
        val harness = ServiceHarness()
        harness.press(app.msime.android.keyboard.KeyAction.Language)
        listOf(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_D).forEach { assertTrue(harness.key(it)) }
        val controller = harness.service.privately("hardware")!!.privately("controller") as HardwareController
        controller.onKeyDown(Stroke(KeyEvent.KEYCODE_NUMPAD_DIVIDE, '/'), 0L)
        assertEquals("and", harness.committed.joinToString(""))
    }
}
