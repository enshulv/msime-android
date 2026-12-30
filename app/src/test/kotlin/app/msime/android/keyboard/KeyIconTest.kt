/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KeyIconTest {
    private val keyboard = KeyboardView(RuntimeEnvironment.getApplication())

    @Test
    fun shiftLooksDifferentWhenOffOnAndLocked() {
        assertEquals(R.drawable.ic_material_shift, keyboard.shiftGlyph)

        keyboard.setShiftActive(true)
        assertEquals(R.drawable.ic_material_shift_on, keyboard.shiftGlyph)

        keyboard.shiftLocked = true
        assertEquals(R.drawable.ic_material_shift_lock, keyboard.shiftGlyph)
    }
}
