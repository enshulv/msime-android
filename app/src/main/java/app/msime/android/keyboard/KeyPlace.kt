/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import kotlin.math.max

internal data class KeyPlace(val row: Int, val column: Int)

private const val BOTTOM_ROW_CONCEDES = 0.4f
private const val LETTER_CLAIM = 0.25f
internal const val FIRST_ROW_CLAIM = 0.3f

internal fun keyNearest(faces: List<List<RectF>>, x: Float, y: Float): KeyPlace? = nearest(faces, x, aimed(faces, y))

private fun aimed(faces: List<List<RectF>>, y: Float): Float {
    val rows = faces.filter { it.isNotEmpty() }
    if (rows.size < 2) return y
    val bottom = rows.last().first()
    val above = rows[rows.size - 2].first()
    val gap = bottom.top - above.bottom
    return if (gap > 0 && y > above.bottom && y < bottom.top + gap * BOTTOM_ROW_CONCEDES) above.bottom else y
}

internal fun letterClaiming(faces: List<List<RectF>>, letters: List<List<Boolean>>, x: Float, y: Float): KeyPlace? {
    var claimed: KeyPlace? = null
    var shortest = Float.MAX_VALUE
    faces.forEachIndexed { row, keys ->
        keys.forEachIndexed { column, face ->
            if (letters[row][column] && claims(faces, letters[row], row, column, x, y)) {
                val dx = outside(x, face.left, face.right)
                val dy = outside(y, face.top, face.bottom)
                val distance = dx * dx + dy * dy
                if (distance < shortest) {
                    shortest = distance
                    claimed = KeyPlace(row, column)
                }
            }
        }
    }
    return claimed
}

private fun claims(
    faces: List<List<RectF>>,
    letters: List<Boolean>,
    row: Int,
    column: Int,
    x: Float,
    y: Float
): Boolean {
    val face = faces[row][column]
    val across = face.width() * LETTER_CLAIM
    val before = faces[row].getOrNull(column - 1)
    val after = faces[row].getOrNull(column + 1)
    val left = if (letters.getOrNull(column - 1) == true) face.left else (before?.right ?: face.left) - across
    val right = if (letters.getOrNull(column + 1) == true) face.right else (after?.left ?: face.right) + across
    val top = if (row == 0) face.top - face.height() * FIRST_ROW_CLAIM else face.top
    return x >= left && x <= right && y >= top && y <= face.bottom
}

private fun nearest(faces: List<List<RectF>>, x: Float, y: Float): KeyPlace? {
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
