/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.statistics

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.msime.android.data.statisticsExecutor
import app.msime.android.privacy.RecordPermit
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose
import app.msime.android.settings.read
import java.time.ZonedDateTime
import java.util.concurrent.Executor

private const val HELD_EVENTS = 100
private const val HELD_MILLIS = 30_000L

class StatisticsRecorder(
    private val store: StatisticsStore,
    private val settings: SettingsStore,
    private val background: Executor,
    private val clock: () -> ZonedDateTime,
    private val later: (Long, () -> Unit) -> Unit
) {
    constructor(context: Context, settings: SettingsStore) : this(
        StatisticsStore(context),
        settings,
        statisticsExecutor,
        { ZonedDateTime.now() },
        { millis, action -> Handler(Looper.getMainLooper()).postDelayed(action, millis) }
    )

    private var lastCommitAt: Long? = null
    private val held = ArrayList<Held>()
    private var events = 0

    fun carryOverLegacy() = background.execute { carryOverLegacyCounts(settings, store) }

    fun committed(permit: RecordPermit, text: CharSequence) {
        if (text.isEmpty()) return
        record(permit) { now ->
            val at = now.toInstant().toEpochMilli()
            val active = activeMillis(lastCommitAt, at)
            lastCommitAt = at
            Increment(now.toLocalDate(), now.hour, CharCounts.of(text), activeMillis = active)
        }
    }

    fun letterKey(permit: RecordPermit) = record(permit) { Increment(it.toLocalDate(), it.hour, keys = 1) }

    fun selected(permit: RecordPermit, index: Int) = record(permit) {
        Increment(it.toLocalDate(), it.hour, firstChoices = if (index == 0) 1 else 0, selections = 1)
    }

    private fun record(permit: RecordPermit, event: (ZonedDateTime) -> Increment) {
        val enabled = settings.read(SettingKeys.StatisticsEnabled)
        if (!enabled || !permit.current) return
        val increment = event(clock())
        val last = held.lastOrNull()
        if (last?.increment?.sameHourAs(increment) == true) {
            held[held.lastIndex] = Held(permit, last.increment + increment)
        } else {
            held.add(Held(permit, increment))
        }
        events++
        if (events == 1) later(HELD_MILLIS, ::flush)
        if (events >= HELD_EVENTS) flush()
    }

    fun flush() {
        if (held.isEmpty()) return
        val due = held.toList()
        held.clear()
        events = 0
        val retention = Retention.of(settings.choose(SettingKeys.StatisticsRetention))
        background.execute { store.add(due.last().permit, due.map { it.increment }, retention) }
    }

    private class Held(val permit: RecordPermit, val increment: Increment)
}
