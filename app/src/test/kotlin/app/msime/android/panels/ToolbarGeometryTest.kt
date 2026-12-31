/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolbarGeometryTest {
    private val five = ToolbarGeometry(411f, 5, 1f)

    @Test
    fun theIconsAreAFixedSlotApartFromTheStart() =
        assertEquals(listOf(23f, 81f, 139f, 197f, 255f), (0 until 5).map(five::center))

    @Test
    fun cellsMeetHalfwayAndTheFirstReachesTheEdge() {
        assertEquals(0f, five.left(0))
        assertEquals(52f, five.right(0))
        assertEquals(52f, five.left(1))
        assertEquals(284f, five.right(4))
    }

    @Test
    fun aRowThatDoesNotFitIsSqueezedBetweenTheSameEnds() {
        val narrow = ToolbarGeometry(320f, 7, 1f)
        assertEquals(23f, narrow.center(0))
        assertEquals(297f, narrow.center(6), 0.01f)
    }

    @Test
    fun thePinnedButtonsStayAtTheEnd() {
        val pinned = ToolbarGeometry(411f, 7, 1f, trailing = 2)
        assertEquals(listOf(32.3f, 87.9f, 143.1f, 197.7f, 253.5f, 322.2f, 378.4f), (0 until 7).map(pinned::center))
        assertEquals(289.9f, pinned.left(5))
        assertEquals(411f, pinned.right(6))
    }

    @Test
    fun aLoneMenuButtonKeepsItsPlace() {
        val one = ToolbarGeometry(411f, 1, 1f)
        assertEquals(23f, one.center(0))
        assertEquals(0f, one.left(0))
        assertEquals(46f, one.right(0))
    }

    @Test
    fun aDragLandsOnTheNearestToolSlotAndNeverOnTheMenu() {
        assertEquals(1, five.dropSlot(-50f))
        assertEquals(1, five.dropSlot(23f))
        assertEquals(2, five.dropSlot(140f))
        assertEquals(4, five.dropSlot(999f))
    }
}
