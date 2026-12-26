/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class OneHandedTest {
    @Test
    fun offTakesTheWholeWindow() = assertEquals(KeyColumn(0, 411), OneHanded.OFF.keyColumn(411, 1f))

    @Test
    fun aPhoneKeepsEightyFivePercentOnTheChosenSide() {
        assertEquals(KeyColumn(62, 349), OneHanded.RIGHT.keyColumn(411, 1f))
        assertEquals(KeyColumn(0, 349), OneHanded.LEFT.keyColumn(411, 1f))
    }

    @Test
    fun aWideWindowStopsAtThreeHundredSixtyDp() {
        assertEquals(KeyColumn(440, 360), OneHanded.RIGHT.keyColumn(800, 1f))
        assertEquals(KeyColumn(0, 720), OneHanded.LEFT.keyColumn(1600, 2f))
    }

    @Test
    fun theButtonOpensOnTheRightAndClosesFromEitherSide() {
        assertEquals(OneHanded.RIGHT, OneHanded.OFF.toggled())
        assertEquals(OneHanded.OFF, OneHanded.LEFT.toggled())
        assertEquals(OneHanded.OFF, OneHanded.RIGHT.toggled())
        assertEquals(OneHanded.LEFT, OneHanded.RIGHT.otherSide())
        assertEquals(OneHanded.RIGHT, OneHanded.LEFT.otherSide())
        assertEquals(OneHanded.OFF, OneHanded.OFF.otherSide())
    }

    @Test
    fun storedValuesReadBack() {
        OneHanded.entries.forEach { assertEquals(it, OneHanded.of(it.value)) }
        assertEquals(OneHanded.OFF, OneHanded.of("sideways"))
    }
}
