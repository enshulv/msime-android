/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.ChineseScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ZhuyinSoftKeyboardTest {
    private fun harness(): ServiceHarness {
        settingsPreferences().edit().putInt("chinese_scheme", ChineseScheme.ZHUYIN.stored).commit()
        return ServiceHarness()
    }

    private fun ServiceHarness.zhuyin(codes: String) = codes.forEach { press(KeyAction.Zhuyin(it)) }

    private val ServiceHarness.nothingSentToTheApp: Boolean
        get() = edits.none { it == "key ${KeyEvent.KEYCODE_ENTER}" }

    @Test
    fun enterCommitsTheWholeConversionWithoutReachingTheApp() {
        val harness = harness()
        harness.zhuyin("su3cl3")
        harness.press(KeyAction.Enter)
        assertEquals(listOf("你好"), harness.committed)
        assertTrue(harness.nothingSentToTheApp)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun enterDropsTheUnfinishedSyllable() {
        val harness = harness()
        harness.zhuyin("su3cl3s")
        harness.press(KeyAction.Enter)
        assertEquals(listOf("你好"), harness.committed)
    }

    @Test
    fun enterOnAnUnfinishedSyllableAloneLeavesNothingBehind() {
        val harness = harness()
        harness.zhuyin("s")
        harness.press(KeyAction.Enter)
        assertEquals(emptyList<String>(), harness.committed)
        assertEquals("setComposingText ", harness.edits.last())
        assertTrue(harness.nothingSentToTheApp)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun deletingTheLastSymbolClearsItFromTheEditor() {
        val harness = harness()
        harness.zhuyin("s")
        harness.press(KeyAction.Delete)
        assertEquals("setComposingText ", harness.edits.last())
    }

    @Test
    fun theCommaKeyCommitsTheConversionWithTheMarkAndDropsTheUnfinishedSyllable() {
        val harness = harness()
        harness.zhuyin("su3cl3s")
        harness.press(KeyAction.Punctuation(','))
        assertEquals(listOf("你好，"), harness.committed)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun aLongPressedMarkBehavesLikeTheOtherMarks() {
        val harness = harness()
        harness.zhuyin("su3cl3s")
        harness.press(KeyAction.Literal("「"))
        assertEquals(listOf("你好「"), harness.committed)
    }

    @Test
    fun aMarkAfterOnlyAnUnfinishedSyllableReplacesIt() {
        val harness = harness()
        harness.zhuyin("s")
        harness.press(KeyAction.Punctuation('.'))
        assertEquals(listOf("。"), harness.committed)
        assertFalse(harness.engine.composing())
    }

    @Test
    fun softSpaceEndsTheSyllableInTheFirstToneThenCommits() {
        val harness = harness()
        harness.zhuyin("j")
        harness.press(KeyAction.Space)
        assertEquals(emptyList<String>(), harness.committed)
        assertTrue(harness.engine.composing())
        harness.press(KeyAction.Space)
        assertEquals(1, harness.committed.size)
        assertFalse(harness.engine.composing())
    }
}
