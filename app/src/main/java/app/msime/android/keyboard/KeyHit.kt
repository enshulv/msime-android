/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import kotlin.math.max

internal data class KeyPlace(val row: Int, val column: Int)

internal fun keyNearest(faces: List<List<RectF>>, x: Float, y: Float): KeyPlace? {
    val rows = faces.indices.filter { faces[it].isNotEmpty() }
    val level = rows.minByOrNull { outside(y, faces[it].first().top, faces[it].first().bottom) } ?: return null
    if (x < faces[level].first().left) return KeyPlace(level, 0)
    if (x > faces[level].last().right) return KeyPlace(level, faces[level].lastIndex)
    var nearest: KeyPlace? = null
    var shortest = Float.MAX_VALUE
    for (row in rows) {
        faces[row].forEachIndexed { column, face ->
            val dx = outside(x, face.left, face.right)
            val dy = outside(y, face.top, face.bottom)
            val distance = dx * dx + dy * dy
            if (distance < shortest) {
                shortest = distance
                nearest = KeyPlace(row, column)
            }
        }
    }
    return nearest
}

private fun outside(value: Float, from: Float, to: Float): Float = max(max(from - value, value - to), 0f)
