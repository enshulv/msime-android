/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class TopRowHeightTest {
    @Test
    fun hundredPercentIsTheShippedRow() = assertEquals(52, TopRowHeight.pixels(100, 800, 1f))

    @Test
    fun theSettingAddsToTheShippedRow() {
        assertEquals(78, TopRowHeight.pixels(150, 800, 1f))
        assertEquals(104, TopRowHeight.pixels(200, 800, 1f))
        assertEquals(208, TopRowHeight.pixels(200, 1600, 2f))
    }

    @Test
    fun theAdditionNeverExceedsSeventeenPercentOfTheWindow() = assertEquals(103, TopRowHeight.pixels(200, 300, 1f))
}
