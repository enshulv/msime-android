/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.statistics

import java.time.LocalDate

data class DayStats(
    val date: LocalDate,
    val chars: CharCounts,
    val activeMillis: Long,
    val keyPresses: Long,
    val firstChoices: Long,
    val selections: Long
) {
    val recorded: Boolean
        get() = chars.total > 0 || activeMillis > 0
}

data class HourStats(val date: LocalDate, val hour: Int, val chars: Long, val activeMillis: Long)

data class CarriedOver(val chars: Long, val keyPresses: Long)

data class Snapshot(
    val days: List<DayStats> = emptyList(),
    val hours: List<HourStats> = emptyList(),
    val carriedOver: CarriedOver? = null
)

data class Increment(
    val date: LocalDate,
    val hour: Int,
    val chars: CharCounts = CharCounts(),
    val activeMillis: Long = 0,
    val keys: Long = 0,
    val firstChoices: Long = 0,
    val selections: Long = 0
) {
    fun sameHourAs(that: Increment) = date == that.date && hour == that.hour

    operator fun plus(that: Increment) = copy(
        chars = chars + that.chars,
        activeMillis = activeMillis + that.activeMillis,
        keys = keys + that.keys,
        firstChoices = firstChoices + that.firstChoices,
        selections = selections + that.selections
    )
}
