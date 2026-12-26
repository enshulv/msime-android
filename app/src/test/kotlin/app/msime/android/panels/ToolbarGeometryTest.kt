/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolbarGeometryTest {
    private val five = ToolbarGeometry(411f, 5, 1f)

    @Test
    fun theEndIconsStayWhereTheyWereAndTheRestAreEven() =
        assertEquals(listOf(23f, 114.25f, 205.5f, 296.75f, 388f), (0 until 5).map(five::center))

    @Test
    fun cellsMeetHalfwayAndTheEndsReachTheEdges() {
        assertEquals(0f, five.left(0))
        assertEquals(68.625f, five.right(0))
        assertEquals(68.625f, five.left(1))
        assertEquals(411f, five.right(4))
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
        assertEquals(2, five.dropSlot(200f))
        assertEquals(4, five.dropSlot(999f))
    }
}
