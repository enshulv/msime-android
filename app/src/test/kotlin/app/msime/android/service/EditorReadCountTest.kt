/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class EditorReadCountTest {
    private fun ServiceHarness.reading(act: ServiceHarness.() -> Unit): List<String> {
        reads.clear()
        act()
        return reads.toList()
    }

    private fun List<String>.wholeReads() = filter { it == "whole" || it == "before 4096" }

    @Test
    fun aBackspaceWithNothingPendingReadsOnlyWhatItDeletes() {
        val harness = ServiceHarness(Editors.direct("前面的字"))
        val reads = harness.reading { press(KeyAction.Delete) }
        assertEquals("前面的", harness.screen)
        assertEquals(listOf("selected", "before 64"), reads)
    }

    @Test
    fun aBackspaceAfterAMarkDoesNotReadTheWholeField() {
        val harness = ServiceHarness(Editors.direct("前面"))
        harness.press(KeyAction.Punctuation(','))
        val reads = harness.reading { press(KeyAction.Delete) }
        assertEquals("前面", harness.screen)
        assertEquals(emptyList<String>(), reads.wholeReads())
    }

    @Test
    fun committingAWordAfterAMarkDoesNotReadTheWholeField() {
        val harness = ServiceHarness(Editors.direct(""))
        harness.press(KeyAction.Punctuation(','))
        harness.type("ni")
        val reads = harness.reading { press(KeyAction.Space) }
        assertFalse(harness.screen.endsWith("ni"))
        assertEquals(emptyList<String>(), reads.wholeReads())
    }

    @Test
    fun aBackspaceInsideAJustTypedPairStillTakesBothMarks() {
        val harness = ServiceHarness(Editors.direct("前"))
        harness.press(KeyAction.Punctuation('('))
        assertEquals("前（）", harness.screen)
        val reads = harness.reading { press(KeyAction.Delete) }
        assertEquals("前", harness.screen)
        assertTrue(reads.toString(), "before 4096" in reads)
        assertFalse("whole" in reads)
    }
}
