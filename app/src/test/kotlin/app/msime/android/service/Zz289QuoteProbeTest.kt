/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Zz289QuoteProbeTest {
    private fun typed(english: Boolean, vararg keys: Any): String {
        val field = Editors.plain()
        val keyboard = ServiceHarness(editor = field)
        if (english) keyboard.press(KeyAction.Language)
        field.settle()
        for (key in keys) {
            when (key) {
                is String -> key.forEach {
                    keyboard.press(KeyAction.Letter(it))
                    field.settle()
                }
                is KeyAction -> keyboard.press(key)
            }
            field.settle()
        }
        return field.marked
    }

    @Test
    fun anApostropheInAnEnglishWordStillBeingTyped() {
        assertEquals("don't|", typed(true, "don", KeyAction.Literal("'"), "t"))
    }

    @Test
    fun anApostropheFromThePunctuationKeyInAnEnglishWord() {
        assertEquals("don't|", typed(true, "don", KeyAction.Punctuation('\''), "t"))
    }

    @Test
    fun aDoubleQuoteRightAfterAnEnglishWordStillBeingTyped() {
        assertEquals("don\"|", typed(true, "don", KeyAction.Literal("\"")))
    }

    @Test
    fun aHeightInFeetAndInches() {
        val keys = arrayOf<Any>(
            KeyAction.Literal("6"),
            KeyAction.Literal("'"),
            KeyAction.Literal("2"),
            KeyAction.Literal("\"")
        )
        assertEquals("6'2\"|", typed(true, *keys))
    }

    @Test
    fun aQuoteAfterLettersPickedFromChinese() {
        assertEquals("ni|", typed(false, "ni", KeyAction.Enter))
    }

    @Test
    fun webFieldWithDoubledPeriodThenAnOldPair() {
        settingsPreferences().edit().putBoolean("android.double_space_period", true).commit()
        val field = Editors.web().also {
            it.replace("（）啊")
            it.tap(3)
            it.settle()
        }
        val keyboard = ServiceHarness(editor = field)
        for (key in listOf(KeyAction.Literal("（"), KeyAction.Literal("好"), KeyAction.Space, KeyAction.Space)) {
            keyboard.press(key)
            field.settle()
        }
        assertEquals("（）啊（好。|）", field.marked)
        field.tap(1)
        field.settle()
        keyboard.press(KeyAction.Delete)
        field.settle()
        assertEquals("|）啊（好。）", field.marked)
    }

    @Test
    fun plainTextFieldTypeIsFull() {
        assertEquals(InputType.TYPE_CLASS_TEXT, Editors.plain().info.inputType and InputType.TYPE_MASK_CLASS)
    }
}
