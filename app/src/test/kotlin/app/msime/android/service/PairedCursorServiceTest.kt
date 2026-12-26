/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PairedCursorServiceTest {
    private val field = Editors.direct().also { it.holdsKeys = true }

    private fun ServiceHarness.keys(keys: String) = keys.forEach {
        when {
            it == ' ' -> press(KeyAction.Space)
            it.isLetter() -> press(KeyAction.Letter(it))
            else -> press(KeyAction.Punctuation(it))
        }
    }

    @Test
    fun typingInAPairKeepsBothMarksWhileTheEditorHasNotHandledAnyKeyYet() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(nihao ")
        field.settle()
        assertEquals("（你好|）", field.marked)
    }

    @Test
    fun typingInAPairKeepsTheClosingMarkWhileShiftIsHeld() {
        field.shiftHeld = true
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(")
        field.settle()
        keyboard.keys("nihao ")
        assertEquals("（你好|）", field.marked)
    }

    @Test
    fun steppingOverTheClosingMarkWithShiftHeldSelectsNothing() {
        field.shiftHeld = true
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(")
        field.settle()
        keyboard.keys(")")
        field.settle()
        keyboard.keys("nihao ")
        assertEquals("（）你好|", field.marked)
    }

    @Test
    fun anEditorThatReportsNoTextGetsNoPartnerAndLosesNothing() {
        field.readable = false
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(nihao ")
        field.settle()
        assertEquals("（你好|", field.marked)
    }
}
