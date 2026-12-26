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
    val heightPerWidth: Float,
    val cornerHints: Boolean
) {
    fun place(
        rows: List<List<KeyboardLayouts.Key>>,
        cells: List<List<RectF>>,
        width: Float,
        height: Float,
        density: Float
    ) {
        val side = sideInsetDp * density
        val columnGap = columnGapDp * density
        val rowGap = rowGapDp * density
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
        val QWERTY = KeyboardLayout(KeyboardLayouts::qwerty, 5f, 6f, 12f, 10, 236f, 0f, true)

        val QWERTY_SEMICOLON = KeyboardLayout(KeyboardLayouts::qwertySemicolon, 5f, 6f, 12f, 10, 236f, 0f, true)

        val ROMAJI = KeyboardLayout(KeyboardLayouts::romaji, 5f, 6f, 12f, 10, 236f, 0f, true)

        val JIS = KeyboardLayout(KeyboardLayouts::jis, 4f, 3f, 8f, 12, 270f, 0f, false)

        val NINE_KEY = grid(KeyboardLayouts::nineKey)

        val ZHUYIN = grid(KeyboardLayouts::zhuyin)

        val DATE_TIME = grid(ModeKeyboardRows::dateTime)

        val NUMBERS = grid(ModeKeyboardRows::numbers)

        val FOURTEEN_KEY = letterGroups(KeyboardLayouts::fourteenKey)

        val EIGHTEEN_KEY = letterGroups(KeyboardLayouts::eighteenKey)

        private fun letterGroups(rows: () -> List<List<KeyboardLayouts.Key>>) =
            KeyboardLayout(rows, 5f, 6f, 12f, 0, 236f, 0f, false)

        fun grid(rows: () -> List<List<KeyboardLayouts.Key>>) = KeyboardLayout(rows, 6f, 6f, 10f, 0, 0f, 0.95f, false)
    }
}
