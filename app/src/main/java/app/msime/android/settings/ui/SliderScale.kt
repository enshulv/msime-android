/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import kotlin.math.roundToLong

class SliderScale(
    private val low: Long,
    private val middle: Long,
    private val high: Long,
    private val step: Long,
    private val neutral: Long = middle,
    private val start: Int = MIDDLE
) {
    fun progressOf(value: Long): Int {
        val place = place(value).coerceIn(low, high)
        val below = place < middle
        val span = if (below) middle - low else high - middle
        if (place == middle || span == 0L) return start
        val length = if (below) start else MAX - start
        return start + ((place - middle) * length.toDouble() / span).roundToLong().toInt()
    }

    fun valueAt(progress: Int): Long {
        val offset = progress - start
        val below = offset < 0
        val span = if (below) middle - low else high - middle
        val length = if (below) start else MAX - start
        if (length == 0) return valueFor(middle)
        val steps = (offset.toDouble() * span / length / step).roundToLong()
        return valueFor((middle + steps * step).coerceIn(low, high))
    }

    fun stepped(value: Long, direction: Int): Long {
        val place = place(value)
        val below = middle + Math.floorDiv(place - middle, step) * step
        val above = if (below == place) below else below + step
        val next = if (direction > 0) below + step else above - step
        return when {
            direction > 0 && place >= high -> value
            direction < 0 && place <= low -> value
            else -> valueFor(next.coerceIn(low, high))
        }
    }

    fun side(value: Long): Int = place(value).compareTo(middle).coerceIn(-1, 1)

    fun restingPlace(): Int = start

    private fun place(value: Long): Long = if (value == neutral) middle else value

    private fun valueFor(place: Long): Long = if (place == middle) neutral else place

    companion object {
        const val MIDDLE = 1000
        const val MAX = MIDDLE * 2
    }
}
