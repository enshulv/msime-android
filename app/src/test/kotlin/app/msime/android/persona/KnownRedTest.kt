/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val SEED = 7L

@RunWith(RobolectricTestRunner::class)
class KnownRedTest {
    private val first = Message("s000", "first", emptyList(), null)
    private val second = Message("s001", "second", emptyList(), null)
    private val plan =
        Plan("someone", SEED, JSONObject(), 0, 0, 0, 0, listOf(first, second), false)
    private val entry = KnownRed("someone", "chat", SEED, "first", "wrong", "the reason")

    private fun record(message: Message, vararg kinds: String) =
        Record(message).also { record -> kinds.forEach { record.add(it, 0, "", "") } }

    private fun judge(records: List<Record>, known: KnownRed = entry, model: String = "chat") =
        judgeRound(listOf(known), plan, model, records)

    private fun failed(verdict: Verdict) = verdict.failed.map { it.message.expect }

    @Test
    fun theRegisteredFailureIsTolerated() {
        val verdict = judge(listOf(record(first, "wrong")))

        assertEquals(emptyList<String>(), failed(verdict))
        assertEquals(emptyList<KnownRed>(), verdict.outdated)
    }

    @Test
    fun anotherFailureOfTheSameInputStillFails() {
        assertEquals(listOf("first"), failed(judge(listOf(record(first, "wrong", "missent")))))
    }

    @Test
    fun theSameFailureOfAnotherInputStillFails() {
        val verdict = judge(listOf(record(first, "wrong"), record(second, "wrong")))

        assertEquals(listOf("second"), failed(verdict))
    }

    @Test
    fun aRegistrationCoversOnlyItsPersonaModelAndSeed() {
        val elsewhere = listOf(
            entry.copy(persona = "someone else"),
            entry.copy(model = "web"),
            entry.copy(seed = SEED + 1)
        )
        for (other in elsewhere) {
            val verdict = judge(listOf(record(first, "wrong")), other)

            assertEquals(other.toString(), listOf("first"), failed(verdict))
            assertEquals(other.toString(), emptyList<KnownRed>(), verdict.outdated)
        }
    }

    @Test
    fun aRegistrationThatNothingHitIsOutdated() {
        assertEquals(listOf(entry), judge(listOf(record(first))).outdated)
    }

    @Test
    fun aPartialRunLeavesTheRegistrationsOfTheOtherInputsAlone() {
        assertEquals(emptyList<KnownRed>(), judge(listOf(record(second))).outdated)
    }

    @Test
    fun aRegistrationForAnInputThePlanNoLongerHasIsOutdated() {
        val gone = entry.copy(input = "third")

        assertEquals(listOf(gone), judge(listOf(record(second)), gone).outdated)
    }
}
