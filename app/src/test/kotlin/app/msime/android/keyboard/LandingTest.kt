/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LandingTest {
    private val rows = listOf(
        listOf("g", "h", "j", "k").map { KeyboardLayouts.Key(it, "", KeyAction.Letter(it.single()), 1f, false) }
    )
    private val cells = listOf(List(4) { RectF(it * 40f, 0f, (it + 1) * 40f, 58f) })

    private fun at(x: Float) = landingOn(rows, cells, rows[0][2], x, 29f)!!.neighbours.associate { it.key to it.odds }

    @Test
    fun aTouchOnTheBorderMakesBothKeysAsLikely() {
        assertEquals(100, at(80f)['h'])
    }

    @Test
    fun aTouchOnTheCentreStillReportsItsNeighboursAsUnlikely() {
        val odds = at(100f)
        assertTrue(odds.getValue('h') < 5)
        assertEquals(odds['h'], odds['k'])
    }

    @Test
    fun aKeyThatTypesNoLetterHasNoLanding() {
        val delete = KeyboardLayouts.Key("", "", KeyAction.Delete, 1f, false)
        assertNull(landingOn(listOf(rows[0] + delete), listOf(cells[0] + RectF()), delete, 0f, 0f))
    }
}
