/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.core.MenuPanel
import app.msime.android.data.GlyphFilter
import app.msime.android.engine.activeMode
import app.msime.android.ime.HardwareController
import app.msime.android.ime.QuickModes
import app.msime.android.ime.Stroke
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class QuickModeMenuServiceTest {
    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun ServiceHarness.modes(): QuickModes {
        val field = service.javaClass.getDeclaredField("quickModes").also { it.isAccessible = true }
        return field.get(service) as QuickModes
    }

    private fun Any.privately(name: String): Any? =
        javaClass.getDeclaredField(name).also { it.isAccessible = true }.get(this)

    private fun ServiceHarness.shownLayout(): Any? = keyboardView.privately("layout")

    private fun View.card(title: String): View? {
        if (this !is ViewGroup) return null
        val children = (0 until childCount).map { getChildAt(it) }
        if (isClickable && children.any { it is TextView && it.text.toString() == title }) return this
        return children.firstNotNullOfOrNull { it.card(title) }
    }

    private fun ServiceHarness.chooseFromMenu(title: String) {
        val menu = MenuPanel(application)
        modes().menuItem(menu)!!.action()
        menu.card(title)!!.performClick()
    }

    @Test
    fun theNumberModeOpenedFromTheMenuCalculatesOnItsOwnKeyboard() {
        val keyboard = ServiceHarness()

        keyboard.chooseFromMenu("数字与算式 V")
        assertEquals(KeyboardLayout.NUMBERS, keyboard.shownLayout())

        "1+2".forEach { keyboard.press(KeyAction.Code(it)) }
        keyboard.press(KeyAction.Space)

        assertEquals(listOf("3"), keyboard.committed)
        assertEquals(KeyboardLayout.QWERTY, keyboard.shownLayout())
    }

    @Test
    fun anOperatorTheNumberModeCannotStartWithDoesNothing() {
        val keyboard = ServiceHarness()
        keyboard.chooseFromMenu("数字与算式 V")

        "-+.".forEach { keyboard.press(KeyAction.Code(it)) }

        assertEquals(emptyList<String>(), keyboard.committed)
        assertEquals(KeyboardLayout.NUMBERS, keyboard.shownLayout())

        "5-1".forEach { keyboard.press(KeyAction.Code(it)) }
        keyboard.press(KeyAction.Space)

        assertEquals(listOf("4"), keyboard.committed)
    }

    @Test
    fun theDateModeSwitchesFromDigitsToLettersOnRequest() {
        val keyboard = ServiceHarness()

        keyboard.chooseFromMenu("日期时间 T")
        assertEquals(KeyboardLayout.DATE_TIME, keyboard.shownLayout())

        keyboard.press(KeyAction.ModeLetters)
        assertEquals(KeyboardLayout.QWERTY, keyboard.shownLayout())
    }

    @Test
    fun enterOnAHardwareKeyboardCommitsTheResultOfAnExpression() {
        val keyboard = ServiceHarness()
        keyboard.chooseFromMenu("数字与算式 V")

        listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_ENTER).forEach {
            keyboard.service.onKeyDown(it, KeyEvent(KeyEvent.ACTION_DOWN, it))
            keyboard.service.onKeyUp(it, KeyEvent(KeyEvent.ACTION_UP, it))
        }

        assertEquals(listOf("3"), keyboard.committed)
    }

    @Test
    fun theFunctionMenuOffersTheQuickModes() {
        val keyboard = ServiceHarness()

        keyboard.openMenuPanel()

        val menu = keyboard.menuPanel
        assertNotNull(menu.card("快捷模式"))
    }

    private fun ServiceHarness.hardware(code: Int) {
        service.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
        service.onKeyUp(code, KeyEvent(KeyEvent.ACTION_UP, code))
    }

    @Test
    fun aModeOpenedFromTheNineKeyMenuAfterTypingOnAHardwareKeyboardKeepsItsFirstKey() {
        settingsPreferences().edit().putInt("keyboard_type", 1).commit()
        val keyboard = ServiceHarness()
        listOf(KeyEvent.KEYCODE_N, KeyEvent.KEYCODE_I, KeyEvent.KEYCODE_SPACE).forEach { keyboard.hardware(it) }
        keyboard.edits.clear()

        keyboard.chooseFromMenu("数字与算式 V")
        keyboard.press(KeyAction.Code('1'))

        assertEquals(emptyList<String>(), keyboard.committed)
        assertEquals('V', keyboard.engine.activeMode())
    }

    @Test
    fun theFunctionMenuLeavesOutTheQuickModesWhileSomethingIsBeingComposed() {
        val keyboard = ServiceHarness()
        keyboard.type("ni")
        keyboard.keys.onExpand()

        keyboard.openMenuPanel()

        val menu = keyboard.menuPanel
        assertNull(menu.card("快捷模式"))
    }

    private fun ServiceHarness.numberPad(code: Int, char: Char) {
        val controller = service.privately("hardware")!!.privately("controller") as HardwareController
        controller.onKeyDown(Stroke(code, char), 0L)
    }

    private fun committedAfter(before: Int, code: Int, char: Char, after: Int): List<String> {
        val keyboard = ServiceHarness()
        keyboard.hardware(KeyEvent.KEYCODE_V)
        keyboard.hardware(before)
        keyboard.numberPad(code, char)
        keyboard.hardware(after)
        keyboard.hardware(KeyEvent.KEYCODE_SPACE)
        return keyboard.committed
    }

    @Test
    fun theNumberPadDotAndSlashBelongToAnExpression() {
        assertEquals(
            listOf("4.5"),
            committedAfter(KeyEvent.KEYCODE_9, KeyEvent.KEYCODE_NUMPAD_DIVIDE, '/', KeyEvent.KEYCODE_2)
        )
        assertEquals(
            listOf("壹点伍"),
            committedAfter(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_NUMPAD_DOT, '.', KeyEvent.KEYCODE_5)
        )
    }
}
