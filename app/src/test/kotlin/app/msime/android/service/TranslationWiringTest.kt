/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.R
import app.msime.android.core.MsimeInputService
import app.msime.android.ime.CandidateLongPress
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.KeyAction
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TranslationWiringTest {
    private fun harness(translation: String, on: Boolean = true): ServiceHarness {
        File(application.filesDir, "custom_translations.txt").writeText("你好\t$translation\n")
        settingsPreferences().edit().putBoolean("general.candidate_translations", on).commit()
        return ServiceHarness().also { it.type("nihao") }
    }

    private fun <T> ServiceHarness.member(name: String): T {
        val field = MsimeInputService::class.java.getDeclaredField(name).also { it.isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return field.get(service) as T
    }

    private val back get() = application.getString(R.string.candidate_senses_back)

    private val ServiceHarness.bar: CandidateView get() = member("candidateView")

    private val ServiceHarness.listed get() = bar.visibleCandidates().map { it.text }

    private fun ServiceHarness.comment() = bar.comment(bar.visibleCandidates().first())

    private fun ServiceHarness.menu(label: Int) {
        val longPress: CandidateLongPress = member("longPress")
        longPress.items(0, bar.visibleCandidates().first().text).single {
            it.label == application.getString(label)
        }.action()
    }

    private fun ServiceHarness.hardware(code: Int, meta: Int = 0) =
        service.onKeyDown(code, KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, 0, meta))

    private fun ServiceHarness.controlEnter() = hardware(KeyEvent.KEYCODE_ENTER, KeyEvent.META_CTRL_ON)

    @Test
    fun aTraditionalCandidateIsLookedUpBySimplifiedWord() {
        File(application.filesDir, "custom_translations.txt").writeText("国家\tnation\n")
        settingsPreferences().edit()
            .putBoolean("general.candidate_translations", true)
            .putBoolean("opt_traditional", true)
            .commit()
        val harness = ServiceHarness().also { it.type("guojia") }
        assertEquals("國家", harness.listed.first())
        assertTrue(harness.comment().endsWith(" nation"))
    }

    @Test
    fun theTranslationIsShownBesideTheCandidate() {
        assertEquals("nihao hi", harness("hi").comment())
    }

    @Test
    fun nothingIsShownWhileTranslationIsOff() {
        assertEquals("nihao", harness("hi", on = false).comment())
    }

    @Test
    fun theLongPressMenuCommitsTheOnlySenseAndEndsTheComposition() {
        val harness = harness("n. hi")
        harness.menu(R.string.candidate_translate)
        assertEquals(listOf("hi"), harness.committed)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun severalSensesReplaceTheCandidatesUntilOneIsPicked() {
        val harness = harness("hi; hello")
        harness.menu(R.string.candidate_translate)
        assertEquals(listOf(back, "hi", "hello"), harness.listed)
        harness.service.onCandidateSelected(2)
        assertEquals(listOf("hello"), harness.committed)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun theBackEntryRestoresTheCandidates() {
        val harness = harness("hi; hello")
        harness.menu(R.string.candidate_translate)
        harness.service.onCandidateSelected(0)
        assertEquals("你好", harness.listed.first())
        assertTrue(harness.committed.isEmpty())
    }

    @Test
    fun anyOtherKeyClosesTheSenseListAndStillActs() {
        val harness = harness("hi; hello")
        harness.menu(R.string.candidate_translate)
        harness.press(KeyAction.Delete)
        assertEquals("niha", harness.engine.raw())
        assertFalse(back in harness.listed)
    }

    @Test
    fun controlEnterCommitsTheTranslationOfTheFirstCandidate() {
        val harness = harness("hi")
        assertTrue(harness.controlEnter())
        assertEquals(listOf("hi"), harness.committed)
    }

    @Test
    fun chordsWithMoreModifiersAreNotTranslation() {
        val harness = harness("hi")
        harness.hardware(KeyEvent.KEYCODE_ENTER, KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON)
        assertTrue("hi" !in harness.committed)
    }

    @Test
    fun theBackKeyOnlyClosesTheSenseList() {
        val harness = harness("hi; hello")
        harness.controlEnter()
        assertTrue(harness.hardware(KeyEvent.KEYCODE_BACK))
        assertTrue(harness.engine.composing())
        assertEquals("你好", harness.listed.first())
    }

    @Test
    fun controlEnterBelongsToTheApplicationWhileTranslationIsOff() {
        val harness = harness("hi", on = false)
        assertFalse(harness.controlEnter())
        assertTrue(harness.committed.isEmpty())
    }
}
