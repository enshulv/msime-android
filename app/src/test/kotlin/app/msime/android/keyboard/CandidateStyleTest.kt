/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateStyleTest {
    private val style = CandidateStyle()

    @Test
    fun longCandidatesShrinkAsTheyDidAtTheShippedSize() =
        assertEquals(listOf(20f, 20f, 17f, 15f, 12f), listOf(1, 3, 4, 5, 9).map(style::textSizeSp))

    @Test
    fun theShrinkRatioFollowsTheChosenSize() =
        assertEquals(listOf(28f, 23.8f), listOf(2, 4).map(style.copy(fontSizeSp = 28)::textSizeSp))

    @Test
    fun theFirstCandidateColourFallsBackToTheOthersThenTheTheme() {
        assertEquals(9, style.textColor(chosen = true, theme = 9))
        assertEquals(5, style.copy(textColor = 5).textColor(chosen = true, theme = 9))
        assertEquals(7, style.copy(textColor = 5, firstTextColor = 7).textColor(chosen = true, theme = 9))
        assertEquals(5, style.copy(textColor = 5, firstTextColor = 7).textColor(chosen = false, theme = 9))
    }
}
