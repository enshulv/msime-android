/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EnglishServiceTest {
    private fun english() = ServiceHarness().also { it.press(KeyAction.Language) }

    @Test
    fun spaceCommitsTheTypedLettersWithASpace() {
        val keyboard = english()
        keyboard.type("hel")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("hel "), keyboard.committed)
    }

    @Test
    fun punctuationFollowsTheTypedLettersWithoutASpace() {
        val keyboard = english()
        keyboard.type("hello")
        val mark = keyboard.engine.punctuation(',')
        keyboard.press(KeyAction.Punctuation(','))
        assertEquals(listOf("hello$mark"), keyboard.committed)
    }

    @Test
    fun enterCommitsTheTypedLettersWithoutASpaceAndRemembersTheWord() {
        val keyboard = english()
        keyboard.type("Msime")
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf("Msime"), keyboard.committed)
        keyboard.type("msim")
        assertTrue(keyboard.engine.candidates().any { it.text == "Msime" })
    }
}
