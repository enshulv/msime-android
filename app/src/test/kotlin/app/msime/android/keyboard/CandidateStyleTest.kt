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
    fun theCandidateSizeFollowsOnlyTheSetting() =
        assertEquals(listOf(21f, 29.4f), listOf(style, style.copy(fontSizeSp = 28)).map { it.textSizeSp })

    @Test
    fun theFirstCandidateColourFallsBackToTheOthersThenTheTheme() {
        assertEquals(9, style.textColor(chosen = true, theme = 9))
        assertEquals(5, style.copy(textColor = 5).textColor(chosen = true, theme = 9))
        assertEquals(7, style.copy(textColor = 5, firstTextColor = 7).textColor(chosen = true, theme = 9))
        assertEquals(5, style.copy(textColor = 5, firstTextColor = 7).textColor(chosen = false, theme = 9))
    }
}
