/*
 * SPDX-License-Identifier: GPL-3.0-only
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
    fun theGapDrawnBetweenKeysDoesNotChangeHowLikelyTheNeighboursAre() {
        val gap = 6f
        val drawn = listOf(cells[0].map { RectF(it.left + gap / 2, it.top, it.right - gap / 2, it.bottom) })
        for (x in listOf(84f, 90f, 100f, 115f)) {
            assertEquals(landingOn(rows, cells, rows[0][2], x, 29f), landingOn(rows, drawn, rows[0][2], x, 29f))
        }
    }

    @Test
    fun aKeyThatTypesNoLetterHasNoLanding() {
        val delete = KeyboardLayouts.Key("", "", KeyAction.Delete, 1f, false)
        assertNull(landingOn(listOf(rows[0] + delete), listOf(cells[0] + RectF()), delete, 0f, 0f))
    }

    private fun grid(vararg actions: KeyAction) = listOf(actions.map { KeyboardLayouts.Key("", it, 1f, false) })

    private fun landedOn(rows: List<List<KeyboardLayouts.Key>>, pressed: Int, x: Float): Map<Char, Int>? {
        val cells = listOf(List(rows[0].size) { RectF(it * 80f, 0f, (it + 1) * 80f, 58f) })
        return landingOn(rows, cells, rows[0][pressed], x, 29f)?.neighbours?.associate { it.key to it.odds }
    }

    @Test
    fun aNineKeyReportsTheDigitsBesideIt() {
        val keys = grid(KeyAction.Digit('4'), KeyAction.Digit('5'), KeyAction.Digit('6'), KeyAction.Delete)
        val odds = landedOn(keys, 1, 80f)!!
        assertEquals(100, odds['4'])
        assertEquals(setOf('4', '6'), odds.keys)
    }

    @Test
    fun theDigitsThatSpellNothingAreNotNeighbours() {
        val keys = grid(KeyAction.Digit('1'), KeyAction.Digit('2'), KeyAction.Digit('3'), KeyAction.Digit('0'))
        assertEquals(setOf('3'), landedOn(keys, 1, 120f)!!.keys)
        assertNull(landedOn(keys, 0, 40f))
        assertNull(landedOn(keys, 3, 280f))
    }

    @Test
    fun aGroupedKeyReportsTheCodesBesideIt() {
        val keys = grid(KeyAction.Group("df"), KeyAction.Group("gh"), KeyAction.Group("jk"), KeyAction.Separator)
        val odds = landedOn(keys, 1, 160f)!!
        assertEquals(100, odds['j'])
        assertEquals(setOf('d', 'j'), odds.keys)
    }

    @Test
    fun theCentreOfAWideShortNineKeyDoesNotSuggestTheRowsAboutIt() {
        val keys = listOf("123", "456", "789").map { row ->
            row.map { KeyboardLayouts.Key("", KeyAction.Digit(it), 1f, false) }
        }
        for (height in listOf(58f, 36f, 24f, 16f)) {
            val cells = List(3) { r -> List(3) { RectF(it * 100f, r * height, (it + 1) * 100f, (r + 1) * height) } }
            val centre = cells[1][1]
            val odds = landingOn(keys, cells, keys[1][1], centre.centerX(), centre.centerY())!!.neighbours
            assertTrue(odds.all { it.odds < 5 })
            val border = landingOn(keys, cells, keys[1][1], centre.centerX(), centre.bottom)!!.neighbours
            assertEquals(100, border.first { it.key == '8' }.odds)
        }
    }

    @Test
    fun theCentreOfAWideShortLetterKeyDoesNotSuggestTheRowsAboutIt() {
        val letters = listOf("qwe", "asd", "zxc").map { row ->
            row.map { KeyboardLayouts.Key("$it", "", KeyAction.Letter(it), 1f, false) }
        }
        for (height in listOf(36f, 24f, 16f)) {
            val cells = List(3) { r -> List(3) { RectF(it * 80f, r * height, (it + 1) * 80f, (r + 1) * height) } }
            val centre = cells[1][1]
            val odds = landingOn(letters, cells, letters[1][1], centre.centerX(), centre.centerY())!!.neighbours
            assertTrue(odds.all { it.odds < 5 })
        }
    }
}
