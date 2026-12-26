/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CompositionLossTest {
    @Test
    fun deletingTheWholeCompositionLeavesNothingInTheEditor() {
        val keyboard = ServiceHarness()
        keyboard.type("nih")
        repeat(3) { keyboard.press(KeyAction.Delete) }
        assertEquals("", keyboard.screen)
        keyboard.press(KeyAction.Space)
        assertEquals(" ", keyboard.screen)
    }

    @Test
    fun theHardwareDeleteKeyAlsoLeavesNothingBehind() {
        val keyboard = ServiceHarness()
        keyboard.type("n")
        keyboard.service.onKeyDown(KeyEvent.KEYCODE_DEL, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        assertEquals("", keyboard.screen)
    }

    @Test
    fun theHardwareEscapeKeyRemovesTheComposition() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        val escape = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ESCAPE)
        keyboard.service.onKeyDown(KeyEvent.KEYCODE_ESCAPE, escape)
        assertEquals("", keyboard.screen)
    }

    @Test
    fun swipingDeleteClearsTheCompositionFromTheEditor() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Delete, KeyboardLayouts.ACTION_SWIPE_LEFT)
        assertEquals("", keyboard.screen)
    }

    @Test
    fun deletingAfterACommitKeepsTheCommittedText() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.press(KeyAction.Space)
        keyboard.type("n")
        keyboard.press(KeyAction.Delete)
        assertEquals("你好", keyboard.screen)
    }

    @Test
    fun theHardwareDeleteKeyLeavesNothingInTheEditor() {
        val keyboard = ServiceHarness()
        keyboard.type("n")
        keyboard.service.onKeyDown(KeyEvent.KEYCODE_DEL, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
        assertEquals("", keyboard.screen)
    }
}
