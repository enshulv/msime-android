/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Path
import app.msime.android.skin.KeyShape
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private const val TICKET_NOTCH = 0.12f
private const val CURVE_STEPS = 48
private const val BOX_STEPS = 8
private const val TABLE_ROWS = 100
private const val TOUCHING = 0.001f

private val PEBBLE = arrayOf(
    floatArrayOf(0.35f, 0f, 0.83f, 0f, 1f, 0.04f, 1f, 0.3f),
    floatArrayOf(1f, 0.3f, 1f, 0.85f, 0.9f, 1f, 0.68f, 1f),
    floatArrayOf(0.68f, 1f, 0.18f, 1f, 0f, 0.97f, 0f, 0.7f),
    floatArrayOf(0f, 0.7f, 0f, 0.2f, 0.06f, 0f, 0.35f, 0f)
)

class KeyOutline(private val shape: KeyShape, val width: Float, val height: Float, cornerRadius: Float) {
    private val radius = when (shape) {
        KeyShape.ROUNDED -> min(cornerRadius, min(width, height) / 2f)
        KeyShape.CAPSULE -> min(width, height) / 2f
        KeyShape.TICKET -> min(width, height) * TICKET_NOTCH
        KeyShape.PEBBLE -> 0f
    }

    private val pebbleLeft = FloatArray(if (shape == KeyShape.PEBBLE) TABLE_ROWS + 1 else 0)
    private val pebbleRight = FloatArray(pebbleLeft.size)

    init {
        if (shape == KeyShape.PEBBLE) tabulate()
    }

    fun left(y: Float): Float = when (shape) {
        KeyShape.ROUNDED, KeyShape.CAPSULE -> cornerInset(y)
        KeyShape.TICKET -> notchDepth(y)
        KeyShape.PEBBLE -> pebbleAt(pebbleLeft, y)
    }

    fun right(y: Float): Float = when (shape) {
        KeyShape.PEBBLE -> pebbleAt(pebbleRight, y)
        else -> width - left(y)
    }

    fun fits(left: Float, top: Float, right: Float, bottom: Float, margin: Float): Boolean {
        if (top < margin || bottom > height - margin) return false
        return everyRow(top, bottom) { left >= left(it) + margin && right <= right(it) - margin }
    }

    fun room(top: Float, bottom: Float, margin: Float): Float {
        val centre = width / 2f
        var half = centre
        everyRow(top, bottom) {
            half = min(half, min(centre - left(it), right(it) - centre))
            true
        }
        return max(0f, 2f * (half - margin))
    }

    fun path(): Path = Path().also { path ->
        when (shape) {
            KeyShape.ROUNDED, KeyShape.CAPSULE ->
                path.addRoundRect(0f, 0f, width, height, radius, radius, Path.Direction.CW)

            KeyShape.TICKET -> ticket(path)

            KeyShape.PEBBLE -> pebble(path)
        }
    }

    private inline fun everyRow(top: Float, bottom: Float, accept: (Float) -> Boolean): Boolean {
        val limit = max(0f, height)
        val from = top.coerceIn(0f, limit)
        val to = bottom.coerceIn(from, limit)
        for (step in 0..BOX_STEPS) {
            if (!accept(from + (to - from) * step / BOX_STEPS)) return false
        }
        val middle = height / 2f
        return middle < from || middle > to || accept(middle)
    }

    private fun cornerInset(y: Float): Float {
        val intoCorner = max(radius - y, y - (height - radius))
        if (intoCorner <= 0f) return 0f
        val across = min(intoCorner, radius)
        return radius - sqrt(radius * radius - across * across)
    }

    private fun notchDepth(y: Float): Float {
        val off = abs(y - height / 2f)
        return if (off < radius) sqrt(radius * radius - off * off) else 0f
    }

    private fun tabulate() {
        val points = PEBBLE.flatMap { curve ->
            (0..CURVE_STEPS).map { step ->
                val t = step.toFloat() / CURVE_STEPS
                bezier(curve, 0, t) * width to bezier(curve, 1, t) * height
            }
        }
        for (row in 0..TABLE_ROWS) {
            val y = height * row / TABLE_ROWS
            var least = width
            var most = 0f
            for (index in 1 until points.size) {
                val (x1, y1) = points[index - 1]
                val (x2, y2) = points[index]
                if (y < min(y1, y2) - TOUCHING || y > max(y1, y2) + TOUCHING) continue
                val flat = abs(y2 - y1) < TOUCHING
                val x = if (flat) x1 else x1 + (x2 - x1) * ((y - y1) / (y2 - y1)).coerceIn(0f, 1f)
                least = min(least, if (flat) min(x1, x2) else x)
                most = max(most, if (flat) max(x1, x2) else x)
            }
            pebbleLeft[row] = least
            pebbleRight[row] = most
        }
    }

    private fun pebbleAt(table: FloatArray, y: Float): Float {
        val at = (y / height).coerceIn(0f, 1f) * TABLE_ROWS
        val row = at.toInt().coerceAtMost(TABLE_ROWS - 1)
        return table[row] + (table[row + 1] - table[row]) * (at - row)
    }

    private fun bezier(curve: FloatArray, axis: Int, t: Float): Float {
        val u = 1f - t
        return u * u * u * curve[axis] + 3 * u * u * t * curve[2 + axis] +
            3 * u * t * t * curve[4 + axis] + t * t * t * curve[6 + axis]
    }

    private fun ticket(path: Path) {
        val middle = height / 2f
        path.moveTo(0f, 0f)
        path.lineTo(width, 0f)
        path.lineTo(width, middle - radius)
        path.arcTo(width - radius, middle - radius, width + radius, middle + radius, 270f, -180f, false)
        path.lineTo(width, height)
        path.lineTo(0f, height)
        path.lineTo(0f, middle + radius)
        path.arcTo(-radius, middle - radius, radius, middle + radius, 90f, -180f, false)
        path.close()
    }

    private fun pebble(path: Path) {
        path.moveTo(PEBBLE[0][0] * width, PEBBLE[0][1] * height)
        for (curve in PEBBLE) {
            path.cubicTo(
                curve[2] * width,
                curve[3] * height,
                curve[4] * width,
                curve[5] * height,
                curve[6] * width,
                curve[7] * height
            )
        }
        path.close()
    }
}
