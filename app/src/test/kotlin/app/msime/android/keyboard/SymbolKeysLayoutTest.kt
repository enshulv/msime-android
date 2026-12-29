/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class SymbolKeysLayoutTest {
    private fun faces(row: List<KeyboardLayouts.Key>) = row.map { it.action }

    private val separate = listOf(
        KeyAction.Symbols,
        KeyAction.NumberGrid,
        KeyAction.Punctuation(','),
        KeyAction.Space,
        KeyAction.Punctuation('.'),
        KeyAction.Language,
        KeyAction.Enter
    )

    @Test
    fun theBottomRowPutsTheSymbolAndDigitKeysAheadOfTheCommaAndTheLanguageKeyAfterThePeriod() {
        for (rows in listOf(
            KeyboardLayouts.qwerty(),
            KeyboardLayouts.fourteenKey(),
            KeyboardLayouts.eighteenKey()
        )) {
            assertEquals(separate, faces(rows.last()))
        }
    }

    @Test
    fun combiningPutsOneKeyWhereTheTwoStoodAndKeepsTheRowWidth() {
        for (rows in listOf(KeyboardLayouts.qwerty(), KeyboardLayouts.nineKey())) {
            val combined = KeyboardLayouts.combined(rows)
            assertEquals(rows.dropLast(1), combined.dropLast(1))
            assertEquals(KeyAction.NumberPage, combined.last().first().action)
            assertEquals(rows.last().size - 1, combined.last().size)
            assertEquals(
                rows.last().map { it.weight }.sum(),
                combined.last().map { it.weight }.sum(),
                0.001f
            )
        }
    }

    @Test
    fun theNumberGridKeepsAThreeByThreeBlockAboveZero() {
        val rows = KeyboardLayout.NUMBER_GRID.rows()
        assertEquals("123456789", rows.take(3).flatMap { it.take(3) }.map { it.label }.joinToString(""))
        assertEquals(
            listOf(KeyAction.Symbols, KeyAction.ModeLetters, KeyAction.Direct('0'), KeyAction.Space, KeyAction.Enter),
            faces(rows.last())
        )
    }
}
