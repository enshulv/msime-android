/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF

class KeyboardLayout(
    val rows: () -> List<List<KeyboardLayouts.Key>>,
    val sideInsetDp: Float,
    val columnGapDp: Float,
    val rowGapDp: Float,
    val columns: Int,
    val heightDp: Float,
    val cornerHints: Boolean,
    val marksOnEveryKey: Boolean = false
) {
    fun asTallAs(other: KeyboardLayout) = if (heightDp == other.heightDp) {
        this
    } else {
        KeyboardLayout(rows, sideInsetDp, columnGapDp, rowGapDp, columns, other.heightDp, cornerHints, marksOnEveryKey)
    }

    fun place(
        rows: List<List<KeyboardLayouts.Key>>,
        cells: List<List<RectF>>,
        width: Float,
        height: Float,
        density: Float,
        gapBetweenRowsDp: Float = rowGapDp
    ) {
        val side = sideInsetDp * density
        val columnGap = columnGapDp * density
        val rowGap = gapBetweenRowsDp * density
        val unit = if (columns > 0) (width - side * 2 - columnGap * (columns - 1)) / columns else 0f
        val rowHeight = (height - rowGap * (rows.size - 1)) / maxOf(1, rows.size)
        for (r in rows.indices) {
            val row = rows[r]
            val y = r * (rowHeight + rowGap)
            var totalWeight = 0f
            for (key in row) totalWeight += key.weight
            val inner = width - side * 2 - columnGap * (row.size - 1)
            val rowUnit = minOf(unit, inner / totalWeight)
            var x = if (columns > 0) (width - (rowUnit * totalWeight + columnGap * (row.size - 1))) / 2f else side
            for (c in row.indices) {
                val keyWidth = if (columns > 0) rowUnit * row[c].weight else inner * row[c].weight / totalWeight
                cells[r][c].set(x, y, x + keyWidth, y + rowHeight)
                x += keyWidth + columnGap
            }
        }
    }

    companion object {
        private const val ROW_HEIGHT_DP = 50f

        val QWERTY = lettered(KeyboardLayouts::qwerty)

        val QWERTY_SEMICOLON = lettered(KeyboardLayouts::qwertySemicolon)

        val ROMAJI = lettered(KeyboardLayouts::romaji)

        val JIS = KeyboardLayout(KeyboardLayouts::jis, 4f, 3f, 8f, 12, 270f, false)

        val NINE_KEY = compact(KeyboardLayouts::nineKey)

        val ZHUYIN = compact(KeyboardLayouts::zhuyin)

        val DATE_TIME = weighted(ModeKeyboardRows::dateTime)

        val NUMBERS = weighted(ModeKeyboardRows::numbers)

        val NUMBER_PAGE = weighted(ModeKeyboardRows::numberPage).let {
            KeyboardLayout(it.rows, 5f, 4f, it.rowGapDp, 0, it.heightDp, false, marksOnEveryKey = true)
        }

        val FIELD_NUMBER = weighted(ModeKeyboardRows::fieldNumber)

        val FIELD_PHONE = weighted(ModeKeyboardRows::fieldPhone)

        val FIELD_DATETIME = weighted(ModeKeyboardRows::fieldDateTime)

        val FOURTEEN_KEY = weighted(KeyboardLayouts::fourteenKey)

        val EIGHTEEN_KEY = weighted(KeyboardLayouts::eighteenKey)

        private fun lettered(rows: () -> List<List<KeyboardLayouts.Key>>) = standardRows(rows, 5f, 12f, 10, true)

        private fun weighted(rows: () -> List<List<KeyboardLayouts.Key>>) = standardRows(rows, 5f, 12f, 0, false)

        private fun compact(rows: () -> List<List<KeyboardLayouts.Key>>) = standardRows(rows, 6f, 10f, 0, false)

        private fun standardRows(
            rows: () -> List<List<KeyboardLayouts.Key>>,
            sideInsetDp: Float,
            rowGapDp: Float,
            columns: Int,
            cornerHints: Boolean
        ): KeyboardLayout {
            val count = rows().size
            val heightDp = count * ROW_HEIGHT_DP + (count - 1) * rowGapDp
            return KeyboardLayout(rows, sideInsetDp, 6f, rowGapDp, columns, heightDp, cornerHints)
        }
    }
}
