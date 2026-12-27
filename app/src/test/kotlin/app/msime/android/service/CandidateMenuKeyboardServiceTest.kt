/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CandidateMenuKeyboardServiceTest {
    @Test
    fun typingOnAHardwareKeyboardClosesTheCandidateMenu() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.keys.onCandidateLongPress(0, keyboard.engine.candidates()[0].text, 10f, 10f)
        assertTrue(keyboard.keyPopup.isMenuShowing)
        keyboard.service.onKeyDown(KeyEvent.KEYCODE_A, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_A))
        assertFalse(keyboard.keyPopup.isMenuShowing)
        assertEquals("nihaoa", keyboard.engine.raw())
    }
}
