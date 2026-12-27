/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.inputmethodservice.InputMethodService
import android.text.Selection
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class EditorTakesBackTest {
    private val field = Editors.direct()
    private val keyboard = ServiceHarness(editor = field)

    private fun report(start: Int, end: Int, composingStart: Int = -1, composingEnd: Int = -1) =
        keyboard.service.onUpdateSelection(start, end, start, end, composingStart, composingEnd)

    private fun reportNow() = report(field.selectionEnd, field.selectionEnd, field.composingStart, field.composingEnd)

    @Test
    fun aFieldEmptiedByTheApplicationDropsTheComposition() {
        keyboard.type("ni")
        reportNow()
        field.clearByApp()
        report(0, 0)
        assertFalse(keyboard.engine.composing())
        assertEquals("", field.text)
        keyboard.type("h")
        assertEquals("h", field.text)
    }

    @Test
    fun aFieldEmptiedWithoutAnyReportDoesNotGetTheOldLettersBack() {
        keyboard.type("nihao")
        reportNow()
        field.clearByApp()
        keyboard.type("shijie")
        keyboard.press(KeyAction.Space)
        assertEquals("世界", field.text)
    }

    @Test
    fun aDeleteAfterASilentClearStartsFromNothing() {
        keyboard.type("nihao")
        reportNow()
        field.clearByApp()
        keyboard.press(KeyAction.Delete)
        assertFalse(keyboard.engine.composing())
        assertEquals("", field.text)
    }

    @Test
    fun aHardwareKeyAfterASilentClearDoesNotWriteTheOldWord() {
        keyboard.type("nihao")
        reportNow()
        field.clearByApp()
        keyboard.service.onKeyDown(KeyEvent.KEYCODE_SPACE, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SPACE))
        assertFalse(keyboard.engine.composing())
        assertFalse(field.text, "你好" in field.text)
    }

    private fun replaceConnection(connection: BaseInputConnection) {
        InputMethodService::class.java.getDeclaredField("mStartedInputConnection")
            .also { it.isAccessible = true }
            .set(keyboard.service, connection)
    }

    private fun BaseInputConnection.reportAll() {
        val text = editable!!
        report(
            Selection.getSelectionStart(text),
            Selection.getSelectionEnd(text),
            BaseInputConnection.getComposingSpanStart(text),
            BaseInputConnection.getComposingSpanEnd(text)
        )
    }

    private fun BaseInputConnection.spellAndReport(letters: String) = letters.forEach {
        keyboard.type(it.toString())
        reportAll()
    }

    @Test
    fun anEditorWhoseTextBeforeTheCursorLeavesOutTheCompositionLosesNoLetter() {
        val connection = object : BaseInputConnection(View(RuntimeEnvironment.getApplication()), true) {
            override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence {
                val composing = getComposingSpanStart(editable!!)
                val end = if (composing >= 0) composing else Selection.getSelectionStart(editable!!)
                return editable!!.substring(maxOf(0, end - length), end)
            }
        }
        replaceConnection(connection)
        connection.spellAndReport("nihao")
        keyboard.press(KeyAction.Space)
        connection.spellAndReport("shijie")
        keyboard.press(KeyAction.Space)
        connection.editable!!.clear()
        connection.spellAndReport("nihao")
        keyboard.press(KeyAction.Space)
        assertEquals("你好", connection.editable!!.toString())
    }

    @Test
    fun anEditorThatReadsBackNothingKeepsTheComposition() {
        val connection = object : BaseInputConnection(View(RuntimeEnvironment.getApplication()), true) {
            override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence = ""

            override fun getTextAfterCursor(length: Int, flags: Int): CharSequence = ""
        }
        replaceConnection(connection)
        connection.spellAndReport("nihao")
        keyboard.press(KeyAction.Space)
        assertEquals("你好", connection.editable!!.toString())
    }

    @Test
    fun textLeftAfterTheCursorKeepsTheComposition() {
        val connection = BaseInputConnection(View(RuntimeEnvironment.getApplication()), true)
        replaceConnection(connection)
        connection.spellAndReport("ni")
        connection.editable!!.replace(0, connection.editable!!.length, "x")
        Selection.setSelection(connection.editable!!, 0)
        keyboard.type("h")
        assertEquals("nih", keyboard.engine.raw())
    }

    @Test
    fun lateReportsOfOurOwnWritesKeepTheNewComposition() {
        keyboard.type("nihao")
        keyboard.press(KeyAction.Space)
        keyboard.type("ni")
        report(1, 1, 0, 1)
        report(5, 5, 0, 5)
        report(2, 2)
        report(2, 2)
        report(3, 3, 2, 3)
        report(2, 2)
        reportNow()
        assertTrue(keyboard.engine.composing())
        assertEquals("你好ni", field.text)
    }

    @Test
    fun aDiscardedCompositionReportedLateDoesNotDropTheNextOne() {
        keyboard.type("n")
        keyboard.press(KeyAction.Delete)
        keyboard.type("h")
        report(0, 0)
        assertTrue(keyboard.engine.composing())
        assertEquals("h", field.text)
    }

    @Test
    fun aSelectedInlineCompletionIsNotATapAway() {
        keyboard.type("n")
        field.offeredAfterTheCursor("ews")
        report(1, 4, 0, 1)
        assertTrue(keyboard.engine.composing())
        report(1, 4)
        assertTrue(keyboard.engine.composing())
        keyboard.type("i")
        assertEquals("niews", field.text)
    }

    @Test
    fun selectingTextOutsideTheCompositionStillEndsIt() {
        keyboard.type("n")
        field.offeredAfterTheCursor("ews")
        report(2, 4, 0, 1)
        assertFalse(keyboard.engine.composing())
    }

    @Test
    fun tappingIntoTheTextStillEndsTheComposition() {
        keyboard.type("ni")
        report(0, 0, 0, 2)
        assertFalse(keyboard.engine.composing())
    }
}
