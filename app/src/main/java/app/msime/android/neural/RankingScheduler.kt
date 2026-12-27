/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.neural

import java.util.concurrent.Executor

private const val LATEST_DELIVERY_NANOS = 300_000_000L

data class RankingChoices(val sentence: Boolean, val words: Boolean)

interface RankingJob {
    fun run(context: String)

    fun apply(): Boolean

    fun cancel()

    fun free()
}

interface RankingSource {
    fun composingVersion(): Long?

    fun prepare(choices: RankingChoices): RankingJob?
}

class RankingScheduler(
    private val source: RankingSource,
    private val background: Executor,
    private val main: Executor,
    private val choices: () -> RankingChoices,
    private val contextBefore: () -> String,
    private val browsing: () -> Boolean,
    private val changed: () -> Unit
) : AutoCloseable {
    private var seen: Long? = null
    private var pending: RankingJob? = null

    fun refresh() {
        val version = source.composingVersion()
        if (version == seen) return
        seen = version
        pending?.cancel()
        pending = null
        if (version != null) start(version)
    }

    fun forget() {
        seen = null
    }

    private fun start(version: Long) {
        val wanted = choices()
        if (!wanted.sentence && !wanted.words) return
        val context = contextBefore()
        val job = source.prepare(wanted.copy(words = wanted.words && context.isNotEmpty())) ?: return
        pending = job
        val asked = System.nanoTime()
        background.execute {
            job.run(context)
            main.execute { deliver(job, version, asked) }
        }
    }

    private fun deliver(job: RankingJob, version: Long, asked: Long) {
        val current = pending === job && source.composingVersion() == version && !browsing() &&
            System.nanoTime() - asked <= LATEST_DELIVERY_NANOS
        if (pending === job) pending = null
        val updated = current && job.apply()
        job.free()
        if (updated) changed()
    }

    override fun close() {
        pending?.cancel()
        pending = null
        seen = null
    }
}
