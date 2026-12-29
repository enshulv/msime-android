/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class TopRowHeightTest {
    @Test
    fun hundredPercentIsTheShippedRow() = assertEquals(42, TopRowHeight.pixels(100, 800, 1f))

    @Test
    fun theSettingAddsToTheShippedRow() {
        assertEquals(63, TopRowHeight.pixels(150, 800, 1f))
        assertEquals(84, TopRowHeight.pixels(200, 800, 1f))
        assertEquals(168, TopRowHeight.pixels(200, 1600, 2f))
    }

    @Test
    fun theAdditionNeverExceedsSeventeenPercentOfTheWindow() = assertEquals(76, TopRowHeight.pixels(200, 200, 1f))
}
