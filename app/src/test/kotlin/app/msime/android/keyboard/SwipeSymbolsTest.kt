/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SwipeSymbolsTest {
    private val down = KeyboardLayouts.ACTION_SWIPE_DOWN
    private val letter = KeyboardLayouts.Key("a", "@", KeyAction.Letter('a'), 1f, false)

    @Test
    fun aSwipeInTheChosenDirectionGivesTheCornerSymbol() {
        assertEquals("@", SwipeSymbols.symbolFor(letter, down, down))
    }

    @Test
    fun otherDirectionsOtherKeysAndADisabledSwipeGiveNoSymbol() {
        assertNull(SwipeSymbols.symbolFor(letter, KeyboardLayouts.ACTION_SWIPE_UP, down))
        assertNull(SwipeSymbols.symbolFor(letter, down, null))
        assertNull(
            SwipeSymbols.symbolFor(
                KeyboardLayouts.Key("。", "", KeyAction.Punctuation('.'), 1f, true),
                down,
                down
            )
        )
    }
}
