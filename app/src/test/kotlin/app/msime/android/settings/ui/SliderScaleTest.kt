/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SliderScaleTest {
    private val margin = SliderScale(low = -2, middle = 0, high = 12, step = 1)
    private val bar = SliderScale(low = 80, middle = 100, high = 200, step = 5)
    private val height = SliderScale(low = 25, middle = 30, high = 60, step = 1, neutral = 0)

    @Test
    fun theDefaultSitsInTheMiddleWithBothHalvesSpreadEvenly() {
        assertEquals(SliderScale.MIDDLE, margin.progressOf(0))
        assertEquals(0, margin.progressOf(-2))
        assertEquals(SliderScale.MAX, margin.progressOf(12))
        assertEquals(SliderScale.MIDDLE / 2, margin.progressOf(-1))
        assertEquals(SliderScale.MIDDLE * 3 / 2, margin.progressOf(6))
    }

    @Test
    fun bothEndsGiveTheExtremesAndEveryStepComesBackToItsOwnValue() {
        assertEquals(-2L, margin.valueAt(0))
        assertEquals(12L, margin.valueAt(SliderScale.MAX))
        for (value in 80L..200L step 5) assertEquals(value, bar.valueAt(bar.progressOf(value)))
        for (value in -2L..12L) assertEquals(value, margin.valueAt(margin.progressOf(value)))
    }

    @Test
    fun aValueBetweenStepsKeepsItsOwnPlace() {
        val between = bar.progressOf(137)
        assert(between > bar.progressOf(135) && between < bar.progressOf(140)) { "$between" }
        assertEquals(140L, bar.stepped(137, 1))
        assertEquals(135L, bar.stepped(137, -1))
    }

    @Test
    fun steppingStopsAtTheEnds() {
        assertEquals(12L, margin.stepped(12, 1))
        assertEquals(-2L, margin.stepped(-2, -1))
        assertEquals(1L, margin.stepped(0, 1))
        assertEquals(-1L, margin.stepped(0, -1))
    }

    @Test
    fun aValueOutsideTheScaleStaysAtItsEndAndIsNotPulledIn() {
        assertEquals(0, height.progressOf(10))
        assertEquals(10L, height.stepped(10, -1))
        assertEquals(25L, height.stepped(10, 1))
    }

    @Test
    fun theNeutralValueStandsForTheMiddle() {
        assertEquals(SliderScale.MIDDLE, height.progressOf(0))
        assertEquals(0L, height.valueAt(SliderScale.MIDDLE))
        assertEquals(31L, height.stepped(0, 1))
        assertEquals(29L, height.stepped(0, -1))
        assertEquals(0L, height.stepped(31, -1))
        assertEquals(25L, height.valueAt(0))
        assertEquals(60L, height.valueAt(SliderScale.MAX))
    }

    @Test
    fun aScaleThatStartsAtItsDefaultRunsStraightFromTheLeftEnd() {
        val volume = SliderScale(low = 0, middle = 0, high = 100, step = 5, start = 0)
        assertEquals(0, volume.progressOf(0))
        assertEquals(SliderScale.MAX, volume.progressOf(100))
        assertEquals(SliderScale.MIDDLE, volume.progressOf(50))
        assertEquals(50L, volume.valueAt(SliderScale.MIDDLE))
        assertEquals(0L, volume.valueAt(0))
        assertEquals(5L, volume.stepped(0, 1))
        assertEquals(0L, volume.stepped(0, -1))
    }

    @Test
    fun aScaleWithNothingAboveTheMiddleKeepsItAtTheTop() {
        val capped = SliderScale(low = 25, middle = 60, high = 60, step = 1, neutral = 0)
        assertEquals(SliderScale.MIDDLE, capped.progressOf(0))
        assertEquals(0L, capped.valueAt(SliderScale.MAX))
    }
}
