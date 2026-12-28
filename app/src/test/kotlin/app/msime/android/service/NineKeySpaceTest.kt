/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NineKeySpaceTest {
    @Test
    fun theNineKeySpaceTurnsChinesePunctuationIntoTheEnglishOne() {
        settingsPreferences().edit().putBoolean("input.smart_punctuation_space_to_english", true).commit()
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Digit('1'))
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("commitText ，", "delete 1", "commitText ,"), keyboard.edits)
    }

    @Test
    fun theNineKeyCommaPressedAgainBringsTheChineseOneBack() {
        settingsPreferences().edit().putBoolean("input.smart_punctuation_space_to_english", true).commit()
        settingsPreferences().edit().putBoolean("input.smart_punctuation_repeat_to_chinese", true).commit()
        val field = Editors.direct()
        val keyboard = ServiceHarness(editor = field)
        keyboard.press(KeyAction.Digit('1'))
        keyboard.press(KeyAction.Space)
        keyboard.press(KeyAction.Digit('1'))
        assertEquals("，|", field.marked)
    }
}
