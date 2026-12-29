/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

private const val SLACK = 0.5f

internal class CandidateRow(private val count: Int, val start: Float, private val width: (Int) -> Float) {
    private val ends = ArrayList<Float>()

    fun left(index: Int): Float = if (index == 0) start else right(index - 1)

    fun right(index: Int): Float {
        while (ends.size <= index) {
            val next = ends.size
            ends.add((ends.lastOrNull() ?: start) + width(next))
        }
        return ends[index]
    }

    fun aligned(index: Int): Float = left(index) - start

    fun firstFrom(offset: Float): Int {
        var index = 0
        while (index < count - 1 && left(index) < offset - SLACK) index++
        return index
    }

    fun fitting(from: Int, edge: Float): Int {
        var length = 1
        while (from + length < count && right(from + length) <= edge + SLACK) length++
        return length
    }

    fun maxOffset(viewport: Float, reach: Float): Float {
        var index = 0
        while (index < count && right(index) <= reach + viewport) index++
        if (index < count) return reach
        return if (count == 0) 0f else maxOf(0f, right(count - 1) - viewport)
    }
}
