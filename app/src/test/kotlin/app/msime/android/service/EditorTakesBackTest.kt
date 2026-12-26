/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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
