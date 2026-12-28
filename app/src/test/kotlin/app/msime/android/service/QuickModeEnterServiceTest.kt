/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import app.msime.android.data.GlyphFilter
import app.msime.android.engine.enterMode
import app.msime.android.keyboard.KeyAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickModeEnterServiceTest {
    private val enterKey = "key ${KeyEvent.KEYCODE_ENTER}"

    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun vMode(expression: String) = ServiceHarness().also {
        assertTrue(it.engine.enterMode('V'))
        it.type(expression)
    }

    @Test
    fun enterCommitsTheResultOfAnExpressionAndNothingElse() {
        val keyboard = vMode("1+2*3")

        keyboard.press(KeyAction.Enter)

        assertEquals(listOf("7"), keyboard.committed)
        assertFalse(keyboard.engine.composing())
        assertFalse(keyboard.edits.contains(enterKey))
    }

    @Test
    fun enterCommitsAnExpressionThatCannotBeWorkedOutAsTyped() {
        val keyboard = vMode("1+")

        keyboard.press(KeyAction.Enter)

        assertEquals(listOf("V1+"), keyboard.committed)
        assertFalse(keyboard.engine.composing())
        assertFalse(keyboard.edits.contains(enterKey))
    }

    private fun enterAfterTyping(keyboard: ServiceHarness, word: String) {
        keyboard.type(word)
        assertTrue(keyboard.engine.composing())
        keyboard.press(KeyAction.Enter)
        assertTrue(keyboard.edits.contains(enterKey))
    }

    @Test
    fun enterOnAnEnglishWordStillReachesTheApplication() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Language)
        enterAfterTyping(keyboard, "hello")
    }

    @Test
    fun enterOnAPinyinCompositionCommitsTheLettersAndKeepsTheKey() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")

        keyboard.press(KeyAction.Enter)

        assertEquals(listOf("nihao"), keyboard.committed)
        assertFalse(keyboard.edits.contains(enterKey))
    }
}
