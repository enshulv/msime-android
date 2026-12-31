/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import kotlin.math.min
import kotlin.math.roundToInt

object TopRowHeight {
    const val BASE_DP = 52f
    private const val SIDEWAYS_BASE_DP = 44f
    private const val NOTE_DP = 8f
    private const val MAX_ADDED_WINDOW_SHARE = 0.17f

    fun pixels(
        percent: Int,
        windowHeight: Int,
        density: Float,
        sideways: Boolean = false,
        noted: Boolean = false
    ): Int {
        val base = if (sideways) (SIDEWAYS_BASE_DP * density).toInt().toFloat() else BASE_DP * density
        val added = BASE_DP * density * (percent - 100) / 100f
        val note = if (noted && !sideways) (NOTE_DP * density).toInt() else 0
        return (base + note + min(added, windowHeight * MAX_ADDED_WINDOW_SHARE)).roundToInt()
    }
}
