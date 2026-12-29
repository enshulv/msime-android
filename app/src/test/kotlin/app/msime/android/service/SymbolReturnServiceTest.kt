/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import app.msime.android.core.PanelView
import app.msime.android.data.RecentItems
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.panels.UnifiedPanelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class SymbolReturnServiceTest {
    private val field = Editors.direct()

    private fun harness() = ServiceHarness(editor = field)

    private val ServiceHarness.rows get() = keyboardView.shownLayout.rows

    private fun ServiceHarness.onPage() = rows === KeyboardLayout.NUMBER_PAGE.rows

    private fun ServiceHarness.onGrid() = rows === KeyboardLayout.NUMBER_GRID.rows

    private fun ServiceHarness.page() = press(KeyAction.NumberPage)

    @Test
    fun aMarkOnTheSymbolPageReturnsToTheLetters() {
        val keyboard = harness()
        keyboard.page()
        keyboard.press(KeyAction.Punctuation('?'))
        assertEquals(false, keyboard.onPage())
    }

    @Test
    fun digitsStayAndTheMarksThatFollowADigitStayToo() {
        val keyboard = harness()
        keyboard.page()
        keyboard.press(KeyAction.Literal("1"))
        assertEquals(true, keyboard.onPage())
        keyboard.press(KeyAction.Punctuation(':'))
        assertEquals(true, keyboard.onPage())
        keyboard.press(KeyAction.Literal("2"))
        keyboard.press(KeyAction.Literal("%"))
        assertEquals(true, keyboard.onPage())
        keyboard.press(KeyAction.Punctuation('?'))
        assertEquals(false, keyboard.onPage())
    }

    @Test
    fun theLockKeepsThePageUntilItIsReleased() {
        val keyboard = harness()
        keyboard.page()
        keyboard.press(KeyAction.SymbolLock)
        keyboard.press(KeyAction.Punctuation('?'))
        assertEquals(true, keyboard.onPage())
        keyboard.press(KeyAction.SymbolLock)
        keyboard.press(KeyAction.Punctuation('!'))
        assertEquals(false, keyboard.onPage())
    }

    @Test
    fun aHeldMarkDoesNotReturn() {
        val keyboard = harness()
        keyboard.page()
        keyboard.press(KeyAction.Literal("#"), KeyboardLayouts.ACTION_LONG_PRESS)
        assertEquals(true, keyboard.onPage())
    }

    @Test
    fun theNumberGridKeepsEverySymbol() {
        val keyboard = harness()
        keyboard.press(KeyAction.NumberGrid)
        assertEquals(true, keyboard.onGrid())
        keyboard.press(KeyAction.Direct('1'))
        keyboard.press(KeyAction.Direct('@'))
        assertEquals(true, keyboard.onGrid())
        keyboard.press(KeyAction.ModeLetters)
        assertEquals(false, keyboard.onGrid())
    }

    @Test
    fun aSymbolFromThePanelReturnsToTheLettersUnderneath() {
        val keyboard = harness()
        keyboard.press(KeyAction.NumberGrid)
        keyboard.press(KeyAction.Symbols)
        keyboard.unified.onItemTap(0, "。")
        assertEquals(View.GONE, (keyboard.unified.view as UnifiedPanelView).parentVisibility())
        assertEquals(false, keyboard.onGrid())
    }

    @Test
    fun anEmojiLeavesThePanelOpen() {
        val keyboard = harness()
        keyboard.press(KeyAction.Punctuation(','), KeyboardLayouts.ACTION_TAP)
        keyboard.press(KeyAction.Enter, KeyboardLayouts.ACTION_LONG_PRESS)
        keyboard.unified.onItemTap(0, "😀")
        assertEquals(View.VISIBLE, (keyboard.unified.view as UnifiedPanelView).parentVisibility())
    }

    @Test
    fun theSymbolsUsedAreRememberedOutsidePasswords() {
        val keyboard = harness()
        keyboard.press(KeyAction.Symbols)
        keyboard.unified.onItemTap(0, "※")
        assertEquals("※", RecentItems(application).symbols().first())
        keyboard.press(KeyAction.Symbols)
        keyboard.unified.onItemTap(0, "😀")
        assertNotEquals(emptyList<String>(), RecentItems(application).symbols())
    }

    private fun UnifiedPanelView.parentVisibility() = (parent as View).visibility
}
