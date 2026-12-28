/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

internal data class TileSize(val columns: Int, val rows: Int)

internal data class Tile(val index: Int, val row: Int, val column: Int, val size: TileSize)

internal fun flowTiles(start: Int, total: Int, columns: Int, rows: Int, sizeOf: (Int) -> TileSize): List<Tile> {
    val tiles = ArrayList<Tile>()
    var row = 0
    var column = 0
    var tallest = 1
    for (index in start until total) {
        val size = sizeOf(index)
        if (column + size.columns > columns) {
            row += tallest
            column = 0
            tallest = 1
        }
        if (row + size.rows > rows) break
        tiles.add(Tile(index, row, column, size))
        column += size.columns
        tallest = maxOf(tallest, size.rows)
    }
    return tiles
}
