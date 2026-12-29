/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PairedDeleteServiceTest {
    private val field = Editors.direct()

    private fun ServiceHarness.keys(keys: String) = keys.forEach {
        when {
            it == ' ' -> press(KeyAction.Space)
            it.isLetter() -> press(KeyAction.Letter(it))
            else -> press(KeyAction.Punctuation(it))
        }
        reportCursor()
    }

    private fun ServiceHarness.delete(gesture: Int = KeyboardLayouts.ACTION_TAP) {
        press(KeyAction.Delete, gesture)
        reportCursor()
    }

    @Test
    fun aDeletionInsideAPairKeepsTheClosingMarkSteppedOver() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(nihao ")
        keyboard.delete()
        keyboard.keys("hao )")
        assertEquals("（你好）|", field.marked)
    }

    @Test
    fun deletingInsideTheEmptyPairTakesBothMarksAndForgetsIt() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(")
        keyboard.delete()
        keyboard.keys(")")
        assertEquals("）|", field.marked)
    }

    @Test
    fun deletingInAnEmptyPairThatWasAlreadyThereTakesOnlyTheOpeningMark() {
        val own = Editors.direct("（）", 1)
        val keyboard = ServiceHarness(editor = own)
        keyboard.delete()
        assertEquals("|）", own.marked)
    }

    @Test
    fun anEmptyPairReachedByMovingTheCursorLosesOnlyTheOpeningMark() {
        val own = Editors.direct("（）")
        val keyboard = ServiceHarness(editor = own)
        keyboard.keys("(")
        keyboard.tapAt(1)
        keyboard.delete()
        assertEquals("|）（）", own.marked)
    }

    @Test
    fun aDeletionInNestedPairsKeepsBothClosingMarks() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("([nihao ")
        keyboard.delete()
        keyboard.keys("])")
        assertEquals("（【你】）|", field.marked)
    }

    @Test
    fun deletingAFinishedInnerPairKeepsTheOuterOne() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("([]")
        keyboard.delete()
        keyboard.delete()
        keyboard.keys(")")
        assertEquals("（）|", field.marked)
    }

    @Test
    fun aSelectionInsideThePairCanBeDeleted() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(nihao ")
        keyboard.selectText(2, 3)
        keyboard.delete()
        keyboard.keys(")")
        assertEquals("（你）|", field.marked)
    }

    @Test
    fun aHeldDeleteRepeatsWithoutLosingThePair() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(nihao ")
        repeat(2) { keyboard.press(KeyAction.Delete) }
        keyboard.reportCursor()
        keyboard.keys(")")
        assertEquals("（）|", field.marked)
    }

    @Test
    fun aSwipedDeleteOutsideComposingDeletesNothing() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(nihao ")
        keyboard.delete(KeyboardLayouts.ACTION_SWIPE_LEFT)
        keyboard.keys(")")
        assertEquals("（你好）|", field.marked)
    }

    @Test
    fun movingTheCursorAfterADeletionForgetsThePair() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(nihao ")
        keyboard.delete()
        keyboard.tapAt(0)
        keyboard.tapAt(2)
        keyboard.keys(")")
        assertEquals("（你）|）", field.marked)
    }

    @Test
    fun selectingTextAwayFromTheCursorForgetsThePair() {
        val keyboard = ServiceHarness(editor = field)
        keyboard.keys("(nihao ")
        keyboard.selectText(0, 1)
        keyboard.tapAt(3)
        keyboard.keys(")")
        assertEquals("（你好）|）", field.marked)
    }
}
