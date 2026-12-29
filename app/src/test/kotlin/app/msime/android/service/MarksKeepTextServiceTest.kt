/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.editor.Editors
import app.msime.android.editor.TextEditorModel
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class MarksKeepTextServiceTest {
    private fun periods() {
        settingsPreferences().edit().putBoolean("android.double_space_period", true).commit()
    }

    private fun ServiceHarness.literal(text: String) {
        press(KeyAction.Literal(text))
        reportCursor()
    }

    private fun ServiceHarness.space() {
        press(KeyAction.Space)
        reportCursor()
    }

    private fun restartOn(keyboard: ServiceHarness, field: TextEditorModel, text: String, at: Int) {
        field.replace(text)
        field.tap(at)
        val info = EditorInfo().also {
            it.inputType = InputType.TYPE_CLASS_TEXT
            it.fieldId = 7
            it.initialSelStart = at
            it.initialSelEnd = at
        }
        keyboard.service.onStartInput(info, true)
        keyboard.service.onStartInputView(info, true)
    }

    @Test
    fun aQuoteOverASelectionBesideItsOwnClosingQuoteWrapsTheSelection() {
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Punctuation('"'))
        keyboard.reportCursor()
        keyboard.literal("你")
        keyboard.literal("好")
        keyboard.selectText(2, 3)
        keyboard.press(KeyAction.Punctuation('"'))
        assertEquals("“你“好”|”", field.marked)
    }

    @Test
    fun anEnglishQuoteOverASelectionBesideItsOwnClosingQuoteWrapsTheSelection() {
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Language)
        keyboard.literal("\"")
        keyboard.literal("你")
        keyboard.literal("好")
        keyboard.selectText(2, 3)
        keyboard.literal("\"")
        assertEquals("\"你\"好\"|\"", field.marked)
    }

    @Test
    fun aClosingBracketOverASelectionReplacesOnlyTheSelection() {
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Punctuation('('))
        keyboard.reportCursor()
        keyboard.literal("你")
        keyboard.literal("好")
        keyboard.selectText(2, 3)
        keyboard.press(KeyAction.Punctuation(')'))
        assertEquals("（你）|）", field.marked)
    }

    @Test
    fun deletingInAnOldEmptyPairAfterADoubleSpacePeriodTakesOneMark() {
        periods()
        val field = Editors.direct("（）啊", 3)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        keyboard.literal("好")
        keyboard.space()
        keyboard.press(KeyAction.Space)
        assertEquals("（）啊（好。|）", field.marked)
        keyboard.tapAt(1)
        keyboard.press(KeyAction.Delete)
        assertEquals("|）啊（好。）", field.marked)
    }

    @Test
    fun deletingASelectionAfterADoubleSpacePeriodDeletesOnlyTheSelection() {
        periods()
        val field = Editors.direct("好世界", 1)
        val keyboard = ServiceHarness(editor = field)
        keyboard.space()
        keyboard.space()
        assertEquals("好。|世界", field.marked)
        keyboard.selectText(2, 4)
        keyboard.press(KeyAction.Delete)
        assertEquals("好。|", field.marked)
    }

    @Test
    fun anotherFieldOfTheSameViewForgetsThePairs() {
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        restartOn(keyboard, field, "甲乙（）", 3)
        keyboard.press(KeyAction.Delete)
        assertEquals("甲乙|）", field.marked)
    }

    @Test
    fun anotherFieldWhoseCursorSitsWhereTheOldOneDidForgetsThePairs() {
        val field = Editors.direct("")
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        restartOn(keyboard, field, "（）甲", 1)
        keyboard.press(KeyAction.Delete)
        assertEquals("|）甲", field.marked)
    }

    @Test
    fun deletingTheSelectedOpeningMarkForgetsItsPair() {
        val field = Editors.direct("（）", 1)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        keyboard.selectText(1, 2)
        keyboard.press(KeyAction.Delete)
        keyboard.reportCursor()
        assertEquals("（|））", field.marked)
        keyboard.press(KeyAction.Delete)
        assertEquals("|））", field.marked)
    }

    @Test
    fun typingOverTheSelectedOpeningMarkForgetsItsPair() {
        val field = Editors.direct("（）", 1)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        keyboard.selectText(1, 2)
        keyboard.literal("好")
        keyboard.press(KeyAction.Delete)
        keyboard.reportCursor()
        assertEquals("（|））", field.marked)
        keyboard.press(KeyAction.Delete)
        assertEquals("|））", field.marked)
    }

    @Test
    fun deletingTheSelectedClosingMarkForgetsItsPair() {
        val field = Editors.direct("（）", 1)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        keyboard.selectText(2, 3)
        keyboard.press(KeyAction.Delete)
        keyboard.reportCursor()
        assertEquals("（（|）", field.marked)
        keyboard.press(KeyAction.Delete)
        assertEquals("（|）", field.marked)
    }

    @Test
    fun deletingInAnOldEmptyPairAfterASpaceRewroteAMarkTakesOneMark() {
        settingsPreferences().edit().putBoolean("input.smart_punctuation_space_to_english", true).commit()
        val field = Editors.direct("（）啊", 3)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        keyboard.press(KeyAction.Punctuation(','))
        keyboard.reportCursor()
        keyboard.press(KeyAction.Space)
        assertEquals("（）啊（,|）", field.marked)
        keyboard.tapAt(1)
        keyboard.press(KeyAction.Delete)
        assertEquals("|）啊（,）", field.marked)
    }

    @Test
    fun movingIntoAnOldEmptyPairDeletesOnlyTheLeftMark() {
        val field = Editors.direct("（）啊", 3)
        val keyboard = ServiceHarness(editor = field)
        keyboard.literal("（")
        assertEquals("（）啊（|）", field.marked)
        keyboard.tapAt(1)
        keyboard.press(KeyAction.Delete)
        assertEquals("|）啊（）", field.marked)
    }

    @Test
    fun anEmptyPairTheKeyboardDidNotWriteLosesOnlyItsLeftMark() {
        val field = Editors.direct("（）", 1)
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Punctuation(','))
        keyboard.reportCursor()
        keyboard.press(KeyAction.Delete)
        keyboard.reportCursor()
        assertEquals("（|）", field.marked)
        keyboard.press(KeyAction.Delete)
        assertEquals("|）", field.marked)
    }

    private fun quoteWhileSpelling(quote: String): String {
        val field = Editors.plain()
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Language)
        field.settle()
        "don".forEach {
            keyboard.press(KeyAction.Letter(it))
            field.settle()
        }
        keyboard.press(KeyAction.Literal(quote))
        field.settle()
        keyboard.press(KeyAction.Letter('t'))
        field.settle()
        return field.marked
    }

    @Test
    fun anApostropheSentWhileAnEnglishWordIsBeingSpeltGetsNoPartner() {
        assertEquals("don't|", quoteWhileSpelling("'"))
    }

    @Test
    fun aDoubleQuoteSentWhileAnEnglishWordIsBeingSpeltGetsNoPartner() {
        assertEquals("don\"t|", quoteWhileSpelling("\""))
    }
}
