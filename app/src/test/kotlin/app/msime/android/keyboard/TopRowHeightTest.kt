/*
 * SPDX-License-Identifier: GPL-3.0-only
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
    fun aRowWithNotesUnderTheCandidatesIsEightTaller() {
        assertEquals(60, TopRowHeight.pixels(100, 800, 1f, noted = true))
        assertEquals(44, TopRowHeight.pixels(100, 800, 1f, sideways = true, noted = true))
        assertEquals(86, TopRowHeight.pixels(150, 800, 1f, noted = true))
    }

    @Test
    fun theAdditionNeverExceedsSeventeenPercentOfTheWindow() = assertEquals(86, TopRowHeight.pixels(200, 200, 1f))
}
