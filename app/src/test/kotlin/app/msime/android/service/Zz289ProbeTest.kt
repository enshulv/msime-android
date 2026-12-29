/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Zz289ProbeTest {
    private fun periods() {
        settingsPreferences().edit().putBoolean("android.double_space_period", true).commit()
    }

    private fun ServiceHarness.literal(text: String) {
        press(KeyAction.Literal(text))
        reportCursor()
    }

    @Test
    fun control_movingIntoAnOldEmptyPairDeletesOnlyTheLeftMark() {
        val field = Editors.direct("（）啊", 3)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        assertEquals("（）啊（|）", field.marked)
        keyboard.tapAt(1)
        keyboard.press(KeyAction.Delete)
        assertEquals("|）啊（）", field.marked)
    }

    @Test
    fun periodInsideAPairThenAnOldEmptyPair() {
        periods()
        val field = Editors.direct("（）啊", 3)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        keyboard.literal("好")
        keyboard.press(KeyAction.Space)
        keyboard.reportCursor()
        keyboard.press(KeyAction.Space)
        assertEquals("（）啊（好。|）", field.marked)
        keyboard.tapAt(1)
        keyboard.press(KeyAction.Delete)
        assertEquals("|）啊（好。）", field.marked)
    }

    @Test
    fun quoteOverASelectionBesideItsOwnClosingQuote() {
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Punctuation('"'))
        keyboard.reportCursor()
        keyboard.literal("你")
        keyboard.literal("好")
        assertEquals("“你好|”", field.marked)
        keyboard.selectText(2, 3)
        keyboard.press(KeyAction.Punctuation('"'))
        assertEquals("“你“好”|”", field.marked)
    }

    @Test
    fun englishQuoteOverASelectionBesideItsOwnClosingQuote() {
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Language)
        keyboard.literal("\"")
        keyboard.literal("你")
        keyboard.literal("好")
        assertEquals("\"你好|\"", field.marked)
        keyboard.selectText(2, 3)
        keyboard.literal("\"")
        assertEquals("\"你\"好\"|\"", field.marked)
    }

    @Test
    fun deletingASelectionThatStartsAtTheNewPeriod() {
        periods()
        val field = Editors.direct("好世界", 1)
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Space)
        keyboard.reportCursor()
        keyboard.press(KeyAction.Space)
        assertEquals("好。|世界", field.marked)
        keyboard.selectText(2, 4)
        keyboard.press(KeyAction.Delete)
        assertEquals("好。|", field.marked)
    }

    @Test
    fun anotherFieldOfTheSameViewThatOpensInsideItsOwnEmptyPair() {
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        field.replace("甲乙（）")
        field.tap(3)
        val info = EditorInfo().also {
            it.inputType = InputType.TYPE_CLASS_TEXT
            it.fieldId = 7
            it.initialSelStart = 3
            it.initialSelEnd = 3
        }
        keyboard.service.onStartInput(info, true)
        keyboard.service.onStartInputView(info, true)
        keyboard.press(KeyAction.Delete)
        assertEquals("甲乙|）", field.marked)
    }

    @Test
    fun selectedOpeningMarkIsDeletedThenAnOldPairLosesItsRightHalf() {
        val field = Editors.direct("（）", 1)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        assertEquals("（（|））", field.marked)
        keyboard.selectText(1, 2)
        keyboard.press(KeyAction.Delete)
        keyboard.reportCursor()
        assertEquals("（|））", field.marked)
        keyboard.press(KeyAction.Delete)
        assertEquals("|））", field.marked)
    }

    private fun systemField(initial: String, at: Int) = Editors.plain().also {
        it.replace(initial)
        it.tap(at)
        it.settle()
    }

    @Test
    fun system_periodInsideAPairThenAnOldEmptyPair() {
        periods()
        val field = systemField("（）啊", 3)
        val keyboard = ServiceHarness(editor = field)
        fun key(action: KeyAction) {
            keyboard.press(action)
            field.settle()
        }
        key(KeyAction.Literal("（"))
        key(KeyAction.Literal("好"))
        key(KeyAction.Space)
        key(KeyAction.Space)
        assertEquals("（）啊（好。|）", field.marked)
        field.tap(1)
        field.settle()
        key(KeyAction.Delete)
        assertEquals("|）啊（好。）", field.marked)
    }

    @Test
    fun system_controlWithoutThePeriod() {
        val field = systemField("（）啊", 3)
        val keyboard = ServiceHarness(editor = field)
        fun key(action: KeyAction) {
            keyboard.press(action)
            field.settle()
        }
        key(KeyAction.Literal("（"))
        key(KeyAction.Literal("好"))
        assertEquals("（）啊（好|）", field.marked)
        field.tap(1)
        field.settle()
        key(KeyAction.Delete)
        assertEquals("|）啊（好）", field.marked)
    }

    @Test
    fun system_deletingASelectionThatStartsAtTheNewPeriod() {
        periods()
        val field = systemField("好世界", 1)
        val keyboard = ServiceHarness(editor = field)
        fun key(action: KeyAction) {
            keyboard.press(action)
            field.settle()
        }
        key(KeyAction.Space)
        key(KeyAction.Space)
        assertEquals("好。|世界", field.marked)
        field.select(2, 4)
        field.settle()
        key(KeyAction.Delete)
        assertEquals("好。|", field.marked)
    }

    @Test
    fun system_quoteOverASelectionBesideItsOwnClosingQuote() {
        val field = systemField("", 0)
        val keyboard = ServiceHarness(editor = field)
        fun key(action: KeyAction) {
            keyboard.press(action)
            field.settle()
        }
        key(KeyAction.Punctuation('"'))
        key(KeyAction.Literal("你"))
        key(KeyAction.Literal("好"))
        assertEquals("“你好|”", field.marked)
        field.select(2, 3)
        field.settle()
        key(KeyAction.Punctuation('"'))
        assertEquals("“你“好”|”", field.marked)
    }
}
