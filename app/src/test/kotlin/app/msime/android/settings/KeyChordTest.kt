/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyChordTest {
    @Test
    fun parsesControlAndControlShiftCombinations() {
        val table = mapOf(
            "Ctrl+Period" to KeyChord(false, KeyEvent.KEYCODE_PERIOD),
            "Ctrl+Shift+Space" to KeyChord(true, KeyEvent.KEYCODE_SPACE),
            "Ctrl+Shift+KeyE" to KeyChord(true, KeyEvent.KEYCODE_E),
            "Ctrl+KeyA" to KeyChord(false, KeyEvent.KEYCODE_A),
            "Ctrl+KeyZ" to KeyChord(false, KeyEvent.KEYCODE_Z),
            "Ctrl+Digit0" to KeyChord(false, KeyEvent.KEYCODE_0),
            "Ctrl+Digit9" to KeyChord(false, KeyEvent.KEYCODE_9),
            "Ctrl+Shift+Semicolon" to KeyChord(true, KeyEvent.KEYCODE_SEMICOLON)
        )
        for ((text, chord) in table) {
            assertEquals(text, chord, KeyChord.parse(text))
        }
    }

    @Test
    fun rejectsEverythingElse() {
        val rejected = listOf(
            "", "Period", "Shift+Period", "Alt+Period", "Meta+Space", "Ctrl+Alt+Space", "Ctrl+Space",
            "Ctrl+", "Ctrl+Shift", "Ctrl+Nope", "Ctrl+Key1", "Ctrl+DigitA", "Shift+Ctrl+KeyE", "ctrl+Period"
        )
        for (text in rejected) assertNull(text, KeyChord.parse(text))
    }
}
