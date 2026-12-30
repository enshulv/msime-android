/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class TopRowHeightTest {
    @Test
    fun hundredPercentIsTheShippedRow() = assertEquals(44, TopRowHeight.pixels(100, 800, 1f))

    @Test
    fun theSettingAddsToTheShippedRow() {
        assertEquals(66, TopRowHeight.pixels(150, 800, 1f))
        assertEquals(88, TopRowHeight.pixels(200, 800, 1f))
        assertEquals(176, TopRowHeight.pixels(200, 1600, 2f))
    }

    @Test
    fun theAdditionNeverExceedsSeventeenPercentOfTheWindow() = assertEquals(78, TopRowHeight.pixels(200, 200, 1f))
}
