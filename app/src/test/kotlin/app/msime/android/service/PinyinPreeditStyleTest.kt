/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class PinyinPreeditStyleTest {
    @Before
    fun chooseThePinyinStyle() {
        settingsPreferences().edit().clear().putString("appearance.inline_preedit_style", "pinyin").commit()
    }

    @Test
    fun theFieldShowsSyllablesAndSpaceCommitsTheFirstWord() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        assertEquals("ni hao", keyboard.screen)

        keyboard.press(KeyAction.Space)

        assertEquals("你好", keyboard.screen)
    }

    @Test
    fun backspaceShortensTheSyllablesUntilNothingIsLeft() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")

        val shown = List(5) {
            keyboard.press(KeyAction.Delete)
            keyboard.screen
        }

        assertEquals(listOf("ni ha", "ni h", "ni", "n", ""), shown)
    }
}
