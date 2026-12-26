/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import kotlin.math.min
import kotlin.math.roundToInt

private const val WINDOW_SHARE = 0.85f
private const val MAX_WIDTH_DP = 360f

data class KeyColumn(val left: Int, val width: Int)

enum class OneHanded(val value: String) {
    OFF("off"),
    LEFT("left"),
    RIGHT("right");

    fun toggled(): OneHanded = if (this == OFF) RIGHT else OFF

    fun otherSide(): OneHanded = when (this) {
        OFF -> OFF
        LEFT -> RIGHT
        RIGHT -> LEFT
    }

    fun keyColumn(windowWidth: Int, density: Float): KeyColumn {
        if (this == OFF) return KeyColumn(0, windowWidth)
        val width = min((windowWidth * WINDOW_SHARE).roundToInt(), (MAX_WIDTH_DP * density).roundToInt())
        return KeyColumn(if (this == LEFT) 0 else windowWidth - width, width)
    }

    companion object {
        fun of(value: String): OneHanded = entries.firstOrNull { it.value == value } ?: OFF
    }
}
