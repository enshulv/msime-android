/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import kotlin.math.abs

private const val EDGE_CENTER_DP = 23f
private const val SLOT_DP = 58f

class ToolbarGeometry(private val width: Float, private val count: Int, density: Float, private val trailing: Int = 0) {
    private val edge = EDGE_CENTER_DP * density
    private val step = if (count > 1) minOf(SLOT_DP * density, (width - 2 * edge) / (count - 1)) else 2 * edge
    private val leading = count - trailing

    fun center(slot: Int): Float = if (slot < leading) edge + slot * step else width - edge - (count - 1 - slot) * step

    fun left(slot: Int): Float = if (slot == 0) 0f else center(slot) - step / 2f

    fun right(slot: Int): Float = when {
        count == 1 -> 2 * edge
        trailing > 0 && slot == count - 1 -> width
        else -> center(slot) + step / 2f
    }

    fun dropSlot(x: Float): Int = (1 until leading).minByOrNull { abs(center(it) - x) } ?: 0
}
