/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import android.content.Context
import android.os.Looper
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.data.PhraseBook
import app.msime.android.data.Tally
import app.msime.android.data.backup.mainEngineThread
import app.msime.android.data.openSeedRepository
import java.util.concurrent.Callable
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val DICTIONARY = "11111111-2222-3333-4444-555555555555"
private const val BLOCKED_MILLIS = 300L
private const val WAIT_STEPS = 2000
private const val WAIT_STEP_MILLIS = 10L
private const val MOST_SHARED_PHRASES = 200
private const val MOST_SHARED_WORDS = 128
private const val FIRST_HANZI = 0x4E00
private const val NANOS_PER_MILLI = 1_000_000
private const val TURNS_FOR_THE_MOST_PHRASES = 6
private const val TURNS_TO_READ_THE_PHRASES = 3
private const val TURNS_TO_INSTALL_A_DICTIONARY = 5
private const val MOST_BATCH_CHARACTERS = 8_000

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommunityThreadTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val phrases = InstalledPhrases(context, mainEngineThread)
    private val dictionaries = SharedDictionaries({ openSeedRepository(context) }, mainEngineThread)
    private val background = Executors.newFixedThreadPool(2)

    @After
    fun close() {
        background.shutdownNow()
    }

    private fun words(count: Int) = ResourceWork(
        DICTIONARY,
        "编程词",
        "",
        "a",
        1,
        ResourceContent.Words(
            (0 until count).map { SharedWord("pinyin", "yue'zhan", "玥栈" + (FIRST_HANZI + it).toChar(), 5) }
        )
    )

    private fun <T> started(action: () -> T): Future<T> = background.submit(Callable(action))

    private fun <T> Future<T>.onceTheMainThreadRuns(): T {
        repeat(WAIT_STEPS) {
            shadowOf(Looper.getMainLooper()).idle()
            if (isDone) return get()
            Thread.sleep(WAIT_STEP_MILLIS)
        }
        return get(1, TimeUnit.SECONDS)
    }

    private fun keyboard(): PhraseBook {
        val engine = MsimeEngine()
        BundledDictionaries.open(engine, context)
        return PhraseBook(engine)
    }

    private fun millis(action: () -> Unit): Long {
        val started = System.nanoTime()
        action()
        return (System.nanoTime() - started) / NANOS_PER_MILLI
    }

    @Test
    fun theEngineIsOnlyTouchedOnTheMainThread() {
        val adding = started { phrases.add(listOf("晚安")) }
        val installing = started { dictionaries.install(words(1)) }
        Thread.sleep(BLOCKED_MILLIS)

        assertFalse(adding.isDone)
        assertFalse(installing.isDone)
        keyboard().use { assertEquals(emptySet<String>(), it.texts("cyy")) }

        adding.onceTheMainThreadRuns()
        installing.onceTheMainThreadRuns()
    }

    @Test
    fun twoThingsGottenAtOnceWhileTheKeyboardIsOpenBothArrive() {
        keyboard().use { open ->
            val adding = started { phrases.add((1..MOST_SHARED_PHRASES).map { "短语$it" }) }
            val installing = started { dictionaries.install(words(MOST_SHARED_WORDS)) }

            assertEquals(Tally(MOST_SHARED_PHRASES, 0, 0), adding.onceTheMainThreadRuns())
            assertTrue(installing.onceTheMainThreadRuns() is DictionaryInstall.Installed)
            assertEquals(MOST_SHARED_PHRASES, open.texts("cyy").size)
        }
        assertEquals(setOf(DICTIONARY), dictionaries.revisions().keys)
    }

    @Test
    fun aLargePackIsWrittenInSeveralTurnsOfTheMainThread() {
        var turns = 0
        val counting = Executor { task ->
            turns++
            task.run()
        }
        val texts = (1..MOST_SHARED_PHRASES).map { "短语$it" }

        assertEquals(Tally(MOST_SHARED_PHRASES, 0, 0), InstalledPhrases(context, counting).add(texts))

        assertEquals(TURNS_FOR_THE_MOST_PHRASES, turns)
        assertEquals(MOST_SHARED_PHRASES, InstalledPhrases(context, mainEngineThread).texts().size)
    }

    @Test
    fun openingReadingAndClosingThePhrasesEachTakeATurnOfTheMainThread() {
        var turns = 0
        InstalledPhrases(context, counted { turns++ }).texts()

        assertEquals(TURNS_TO_READ_THE_PHRASES, turns)
    }

    @Test
    fun everyStepOfInstallingADictionaryIncludingLettingGoOfItTakesATurnOfTheMainThread() {
        var turns = 0
        SharedDictionaries({ openSeedRepository(context) }, counted { turns++ }).install(words(1))

        assertEquals(TURNS_TO_INSTALL_A_DICTIONARY, turns)
    }

    private fun counted(count: () -> Unit) = Executor { task ->
        count()
        task.run()
    }

    @Test
    fun longPhrasesGoInSmallerBatches() {
        val long = (1..MOST_SHARED_PHRASES).map { "长".repeat(1990) + it }

        val batches = phraseBatches(long)

        assertEquals(long, batches.flatten())
        assertTrue(batches.all { batch -> batch.sumOf(String::length) <= MOST_BATCH_CHARACTERS })
    }

    @Test
    fun theLongestTurnOfTheMainThreadIsReported() {
        keyboard().use {
            var longestTurn = 0L
            val timed = Executor { task -> longestTurn = maxOf(longestTurn, millis(task::run)) }
            val timedPhrases = InstalledPhrases(context, timed)
            val timedDictionaries = SharedDictionaries({ openSeedRepository(context) }, timed)
            fun turn(action: () -> Unit): Long {
                longestTurn = 0
                action()
                return longestTurn
            }
            val openMillis = millis { keyboard().close() }
            val usual = turn { timedPhrases.add((1..MOST_SHARED_PHRASES).map { "一句常用的话$it" }) }
            val longest = turn { timedPhrases.add((1..MOST_SHARED_PHRASES).map { "长".repeat(1990) + it }) }
            val words = turn { timedDictionaries.install(words(MOST_SHARED_WORDS)) }
            val texts = turn { timedPhrases.texts() }
            val held = turn { timedDictionaries.revisions() }
            println(
                "main thread millis per turn: open=$openMillis usual=$usual longest=$longest " +
                    "words=$words texts=$texts held=$held"
            )
        }
    }
}
