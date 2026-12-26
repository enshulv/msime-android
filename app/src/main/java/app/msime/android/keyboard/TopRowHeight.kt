/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import kotlin.math.min
import kotlin.math.roundToInt

object TopRowHeight {
    private const val BASE_DP = 52f
    private const val MAX_ADDED_WINDOW_SHARE = 0.17f

    fun pixels(percent: Int, windowHeight: Int, density: Float): Int {
        val base = BASE_DP * density
        val added = base * (percent - 100) / 100f
        return (base + min(added, windowHeight * MAX_ADDED_WINDOW_SHARE)).roundToInt()
    }
}
