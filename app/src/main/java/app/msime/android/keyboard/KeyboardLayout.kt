/*
 * SPDX-License-Identifier: GPL-3.0-only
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
    val columnRows: Int = Int.MAX_VALUE,
    val marksOnEveryKey: Boolean = false,
    val operatorColumn: Boolean = false,
    val bubbles: Boolean = true,
    private val footColumns: List<Float>? = null
) {
    val standsOnColumns: Boolean get() = footColumns != null

    fun asTallAs(other: KeyboardLayout) = if (heightDp == other.heightDp) {
        this
    } else {
        KeyboardLayout(
            rows, sideInsetDp, columnGapDp, rowGapDp, columns, other.heightDp, cornerHints, columnRows,
            marksOnEveryKey, operatorColumn, bubbles, footColumns
        )
    }

    fun onlyRow(keys: List<KeyboardLayouts.Key>) = KeyboardLayout(
        { listOf(keys) },
        sideInsetDp,
        columnGapDp,
        rowGapDp,
        columns,
        heightDp,
        false,
        columnRows = if (standsOnColumns) 0 else Int.MAX_VALUE,
        bubbles = false,
        footColumns = footColumns
    )

    fun place(
        rows: List<List<KeyboardLayouts.Key>>,
        cells: List<List<RectF>>,
        width: Float,
        height: Float,
        density: Float,
        gapBetweenRowsDp: Float = rowGapDp,
        leading: Float = 0f,
        gapBetweenColumnsDp: Float = columnGapDp
    ) {
        val side = sideInsetDp * density
        val columnGap = gapBetweenColumnsDp * density
        val rowGap = gapBetweenRowsDp * density
        val rowHeight = rowHeight(rows.size, height, rowGap)
        for (r in rows.indices) {
            val row = rows[r]
            val y = r * (rowHeight + rowGap)
            val foot = if (r == rows.lastIndex) under(row, width, side, columnGap, leading) else null
            if (foot != null) {
                for (c in row.indices) cells[r][c].set(foot[c].first, y, foot[c].second, y + rowHeight)
                continue
            }
            val start = if (r < columnRows) leading else 0f
            val room = width - start
            val unit = if (columns > 0) (room - side * 2 - columnGap * (columns - 1)) / columns else 0f
            var totalWeight = 0f
            for (key in row) totalWeight += key.weight
            val inner = room - side * 2 - columnGap * (row.size - 1)
            val rowUnit = minOf(unit, inner / totalWeight)
            val centred = (room - (rowUnit * totalWeight + columnGap * (row.size - 1))) / 2f
            var x = start + if (columns > 0) centred else side
            for (c in row.indices) {
                val keyWidth = if (columns > 0) rowUnit * row[c].weight else inner * row[c].weight / totalWeight
                cells[r][c].set(x, y, x + keyWidth, y + rowHeight)
                x += keyWidth + columnGap
            }
        }
    }

    private fun under(
        row: List<KeyboardLayouts.Key>,
        width: Float,
        side: Float,
        gap: Float,
        leading: Float
    ): List<Pair<Float, Float>>? {
        val weights = footColumns ?: return null
        val inner = width - leading - side * 2 - gap * (weights.size - 1)
        val total = weights.sum()
        var x = leading + side
        val above = weights.map { weight ->
            val left = x
            val right = left + inner * weight / total
            x = right + gap
            left to right
        }
        val columns = if (leading > 0f) listOf(side to leading) + above else above
        val spare = columns.size - row.size
        if (spare < 0) return null
        val widest = row.indices.maxBy { row[it].weight }
        var next = 0
        return row.indices.map { index ->
            val first = next
            next += if (index == widest) 1 + spare else 1
            columns[first].first to columns[next - 1].second
        }
    }

    fun columnReach(rowCount: Int, height: Float, rowGap: Float): Float =
        columnRows * (rowHeight(rowCount, height, rowGap) + rowGap) - rowGap

    private fun rowHeight(rowCount: Int, height: Float, rowGap: Float) =
        (height - rowGap * (rowCount - 1)) / maxOf(1, rowCount)

    companion object {
        private const val ROW_HEIGHT_DP = 50f

        val QWERTY = lettered(KeyboardLayouts::qwerty)

        val QWERTY_SEMICOLON = lettered(KeyboardLayouts::qwertySemicolon)

        val ROMAJI = lettered(KeyboardLayouts::romaji)

        val JIS = KeyboardLayout(KeyboardLayouts::jis, 4f, 3f, 8f, 12, 270f, false)

        val NINE_KEY = standardRows(KeyboardLayouts::nineKey, 6f, 12f, 0, false, columnRows = 3, bubbles = false)

        val ZHUYIN = compact(KeyboardLayouts::zhuyin)

        val DATE_TIME = weighted(ModeKeyboardRows::dateTime)

        val NUMBERS = weighted(ModeKeyboardRows::numbers)

        val NUMBER_PAGE = weighted(ModeKeyboardRows::numberPage).let {
            KeyboardLayout(it.rows, 5f, 4f, it.rowGapDp, 0, it.heightDp, false, marksOnEveryKey = true)
        }

        val NUMBER_GRID = weighted(ModeKeyboardRows::numberGrid).let {
            KeyboardLayout(
                it.rows, 6f, 6f, it.rowGapDp, 0, it.heightDp, false, columnRows = 3, operatorColumn = true,
                bubbles = false, footColumns = columnsOf(it.rows)
            )
        }

        val FIELD_NUMBER = keypad(ModeKeyboardRows::fieldNumber)

        val FIELD_PHONE = keypad(ModeKeyboardRows::fieldPhone)

        val FIELD_DATETIME = keypad(ModeKeyboardRows::fieldDateTime)

        val FOURTEEN_KEY = weighted(KeyboardLayouts::fourteenKey)

        val EIGHTEEN_KEY = weighted(KeyboardLayouts::eighteenKey)

        private fun lettered(rows: () -> List<List<KeyboardLayouts.Key>>) = standardRows(rows, 5f, 12f, 10, true)

        private fun weighted(rows: () -> List<List<KeyboardLayouts.Key>>) = standardRows(rows, 5f, 12f, 0, false)

        private fun keypad(rows: () -> List<List<KeyboardLayouts.Key>>) =
            standardRows(rows, 5f, 12f, 0, false, bubbles = false, onColumns = true)

        private fun compact(rows: () -> List<List<KeyboardLayouts.Key>>) = standardRows(rows, 6f, 10f, 0, false)

        private fun standardRows(
            rows: () -> List<List<KeyboardLayouts.Key>>,
            sideInsetDp: Float,
            rowGapDp: Float,
            columns: Int,
            cornerHints: Boolean,
            columnRows: Int = Int.MAX_VALUE,
            bubbles: Boolean = true,
            onColumns: Boolean = false
        ): KeyboardLayout {
            val count = rows().size
            val heightDp = count * ROW_HEIGHT_DP + (count - 1) * rowGapDp
            return KeyboardLayout(
                rows, sideInsetDp, 6f, rowGapDp, columns, heightDp, cornerHints, columnRows,
                bubbles = bubbles, footColumns = if (onColumns) columnsOf(rows) else null
            )
        }

        private fun columnsOf(rows: () -> List<List<KeyboardLayouts.Key>>) = rows().first().map { it.weight }
    }
}

fun searchLayout(rows: List<List<KeyboardLayouts.Key>>) = with(KeyboardLayout.QWERTY) {
    KeyboardLayout({ rows }, sideInsetDp, columnGapDp, rowGapDp, columns, heightDp, true)
}
