/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.neural

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Test

class RankingSchedulerTest {
    private class Job(private val log: MutableList<String>, private val name: String) : RankingJob {
        var applies = true

        override fun run(context: String) {
            log.add("run $name [$context]")
        }

        override fun apply(): Boolean {
            log.add("apply $name")
            return applies
        }

        override fun cancel() {
            log.add("cancel $name")
        }

        override fun free() {
            log.add("free $name")
        }
    }

    private class Source(private val log: MutableList<String>) : RankingSource {
        var version: Long? = null
        var offered = true

        override fun composingVersion() = version

        override fun prepare(choices: RankingChoices): RankingJob? {
            log.add("prepare $version ${choices.sentence} ${choices.words}")
            return if (offered) Job(log, "$version") else null
        }
    }

    private class Queue : Executor {
        val tasks = ArrayDeque<Runnable>()

        override fun execute(command: Runnable) {
            tasks.add(command)
        }

        fun drain() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }

    private val log = mutableListOf<String>()
    private val source = Source(log)
    private val background = Queue()
    private val main = Queue()
    private var choices = RankingChoices(sentence = true, words = true)
    private var context = "前文"
    private var browsing = false
    private var changes = 0
    private val scheduler = RankingScheduler(
        source,
        background,
        main,
        { choices },
        { context },
        { browsing },
        { changes++ }
    )

    private fun type(version: Long?) {
        source.version = version
        scheduler.refresh()
    }

    private fun finish() {
        background.drain()
        main.drain()
    }

    @Test
    fun aResultSlowerThanTheLimitIsDroppedAndFreed() {
        type(1)
        background.drain()
        Thread.sleep(350)
        main.drain()

        assertEquals(listOf("prepare 1 true true", "run 1 [前文]", "free 1"), log)
        assertEquals(0, changes)
    }

    @Test
    fun aResultIsAppliedOnceForTheVersionItWasAskedFor() {
        type(1)
        scheduler.refresh()
        finish()
        scheduler.refresh()

        assertEquals(listOf("prepare 1 true true", "run 1 [前文]", "apply 1", "free 1"), log)
        assertEquals(1, changes)
    }

    @Test
    fun theRankingRunsOnlyOnTheBackgroundExecutor() {
        type(1)

        assertEquals(listOf("prepare 1 true true"), log)
    }

    @Test
    fun aResultForAnOlderVersionIsDroppedAndItsJobCancelled() {
        type(1)
        type(2)
        finish()

        assertEquals(
            listOf(
                "prepare 1 true true",
                "cancel 1",
                "prepare 2 true true",
                "run 1 [前文]",
                "run 2 [前文]",
                "free 1",
                "apply 2",
                "free 2"
            ),
            log
        )
        assertEquals(1, changes)
    }

    @Test
    fun aResultThatArrivesAfterTheVersionMovedWithoutARefreshIsDropped() {
        type(1)
        source.version = 2
        finish()

        assertEquals(listOf("prepare 1 true true", "run 1 [前文]", "free 1"), log)
        assertEquals(0, changes)
    }

    @Test
    fun nothingChangesUnderAUserWhoIsBrowsingTheCandidates() {
        type(1)
        browsing = true
        finish()

        assertEquals(listOf("prepare 1 true true", "run 1 [前文]", "free 1"), log)
        assertEquals(0, changes)
    }

    @Test
    fun endingTheCompositionCancelsTheWork() {
        type(1)
        type(null)
        finish()

        assertEquals(listOf("prepare 1 true true", "cancel 1", "run 1 [前文]", "free 1"), log)
    }

    @Test
    fun withoutContextTheWordsAreNotReranked() {
        context = ""
        type(1)

        assertEquals(listOf("prepare 1 true false"), log)
    }

    @Test
    fun withBothChoicesOffNeitherTheEngineNorTheEditorIsAsked() {
        var asked = 0
        val quiet = RankingScheduler(
            source,
            background,
            main,
            { RankingChoices(sentence = false, words = false) },
            { "${asked++}" },
            { false },
            {}
        )
        source.version = 1
        quiet.refresh()

        assertEquals(emptyList<String>(), log)
        assertEquals(0, asked)
    }

    @Test
    fun anUnchangedListIsNotRedrawnAndForgettingAsksAgain() {
        source.offered = false
        type(1)
        scheduler.forget()
        scheduler.refresh()

        assertEquals(listOf("prepare 1 true true", "prepare 1 true true"), log)
    }

    @Test
    fun closingCancelsWhatIsPending() {
        type(1)
        scheduler.close()
        finish()

        assertEquals(listOf("prepare 1 true true", "cancel 1", "run 1 [前文]", "free 1"), log)
    }
}
