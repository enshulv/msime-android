/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeInputService
import app.msime.android.ime.QuickModes
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardView
import app.msime.android.settings.SettingKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JapaneseServiceTest {
    private fun ServiceHarness.spaceBarLabel(): String {
        val view = MsimeInputService::class.java.getDeclaredField("keyboardView").apply { isAccessible = true }
            .get(service) as KeyboardView
        return KeyboardView::class.java.getDeclaredField("languageLabel").apply { isAccessible = true }
            .get(view) as String
    }

    private fun View.card(title: String): View? {
        if (this !is ViewGroup) return null
        val children = (0 until childCount).map { getChildAt(it) }
        if (isClickable && children.any { it is TextView && it.text.toString() == title }) return this
        return children.firstNotNullOfOrNull { it.card(title) }
    }

    private fun japanese(): ServiceHarness {
        settingsPreferences().edit().putBoolean(SettingKeys.InputMode.STORAGE, true).commit()
        return ServiceHarness()
    }

    private fun ServiceHarness.confirmsWithoutSendingEnter(expected: String) {
        press(KeyAction.Enter)

        assertEquals(listOf(expected), committed)
        assertFalse(edits.contains("key ${KeyEvent.KEYCODE_ENTER}"))

        press(KeyAction.Enter)

        assertTrue(edits.contains("key ${KeyEvent.KEYCODE_ENTER}"))
    }

    @Test
    fun enterOnAJapaneseCompositionOnlyConfirmsIt() {
        val keyboard = japanese()
        keyboard.type("sakana")

        keyboard.confirmsWithoutSendingEnter("sakana")
    }

    @Test
    fun enterInAFieldThatMustNotLearnStillCommitsTheTypedLetters() {
        val keyboard = japanese()
        val info = EditorInfo().also {
            it.inputType = InputType.TYPE_CLASS_TEXT
            it.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        keyboard.service.onStartInput(info, false)
        keyboard.service.onStartInputView(info, false)
        keyboard.type("sakana")

        keyboard.confirmsWithoutSendingEnter("sakana")
    }

    @Test
    fun enterOnATemporaryJapaneseCompositionOnlyConfirmsIt() {
        temporaryJapanese(keepCapitals = false)
        val keyboard = ServiceHarness()
        keyboard.type("Rka")

        keyboard.confirmsWithoutSendingEnter("Rka")
    }

    private fun temporaryJapanese(keepCapitals: Boolean) {
        settingsPreferences().edit()
            .putBoolean(SettingKeys.UtilityRMode.STORAGE, true)
            .putBoolean(SettingKeys.AndroidUppercaseLiteral.STORAGE, keepCapitals)
            .commit()
    }

    @Test
    fun aCapitalRStaysAsTypedWhileCapitalsAreKept() {
        temporaryJapanese(keepCapitals = true)
        val keyboard = ServiceHarness()
        keyboard.type("Rka")
        keyboard.press(KeyAction.Space)

        assertEquals(listOf("Rka"), keyboard.committed)
    }

    @Test
    fun temporaryJapaneseIsStillOpenedFromTheQuickModeMenu() {
        temporaryJapanese(keepCapitals = true)
        val keyboard = ServiceHarness()
        val field = MsimeInputService::class.java.getDeclaredField("quickModes").apply { isAccessible = true }
        val modes = field.get(keyboard.service) as QuickModes
        val menu = MenuPanel(application)
        modes.menuItem(menu)!!.action()
        menu.card("临时日语 R")!!.performClick()
        keyboard.type("ka")
        keyboard.press(KeyAction.Space)

        assertEquals(listOf("か"), keyboard.committed)
    }

    @Test
    fun aCapitalRStartsAnOrdinaryWordUnlessTheModeIsSwitchedOn() {
        val keyboard = ServiceHarness()
        keyboard.type("React")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("React"), keyboard.committed)
    }

    @Test
    fun theLongVowelSymbolJoinsAJapaneseComposition() {
        val keyboard = japanese()
        keyboard.type("ra")
        keyboard.press(KeyAction.Literal("-"))
        assertEquals(emptyList<String>(), keyboard.committed)
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf("ra-"), keyboard.committed)
    }

    @Test
    fun theSpaceBarNamesTheJapaneseState() {
        val keyboard = japanese()
        assertEquals("日语", keyboard.spaceBarLabel())
    }

    private fun ServiceHarness.hardware(code: Int) {
        service.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
        service.onKeyUp(code, KeyEvent(KeyEvent.ACTION_UP, code))
    }

    @Test
    fun aHardwareFunctionKeyCommitsTheWholeCompositionAsKatakana() {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        val keyboard = japanese()
        "sakana".forEach { keyboard.hardware(KeyEvent.KEYCODE_A + (it - 'a')) }

        keyboard.hardware(KeyEvent.KEYCODE_F7)

        assertEquals(listOf("サカナ"), keyboard.committed)
    }

    @Test
    fun hardwareArrowAndDeleteKeysEditInsideTheComposition() {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        val keyboard = japanese()
        "sakana".forEach { keyboard.hardware(KeyEvent.KEYCODE_A + (it - 'a')) }

        keyboard.hardware(KeyEvent.KEYCODE_DPAD_LEFT)
        keyboard.hardware(KeyEvent.KEYCODE_FORWARD_DEL)
        keyboard.hardware(KeyEvent.KEYCODE_F7)

        assertEquals(listOf("サカ"), keyboard.committed)
    }

    private fun markAfterMovingLeft(times: Int): String {
        RuntimeEnvironment.setQualifiers("+keysexposed-qwerty")
        val keyboard = japanese()
        "sakana".forEach { keyboard.hardware(KeyEvent.KEYCODE_A + (it - 'a')) }
        repeat(times) { keyboard.hardware(KeyEvent.KEYCODE_DPAD_LEFT) }
        keyboard.hardware(KeyEvent.KEYCODE_PERIOD)
        return keyboard.committed.joinToString("")
    }

    @Test
    fun aMarkAfterStepsBackInsideTheWordStillConvertsAllOfIt() {
        assertEquals("さかな。", markAfterMovingLeft(1))
    }

    @Test
    fun aMarkWithTheCaretAtTheFrontStillConvertsAllOfTheWord() {
        assertEquals("さかな。", markAfterMovingLeft(3))
    }
}
