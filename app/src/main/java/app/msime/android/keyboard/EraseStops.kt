/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

private const val BEFORE_THE_END = 0.4f

class EraseStops private constructor(private val at: List<Float>) {
    val farthest: Float get() = at.last()

    fun passed(notches: Float): Int = at.binarySearch { if (it <= notches) -1 else 1 }.inv()

    companion object {
        fun even(count: Int) = of(List(count) { 1 })

        fun of(weights: List<Int>): EraseStops {
            require(weights.isNotEmpty())
            var end = 0
            return EraseStops(
                weights.map { weight ->
                    end += weight
                    end - weight * BEFORE_THE_END
                }
            )
        }
    }
}
