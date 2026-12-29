/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import app.msime.android.editor.Framework
import app.msime.android.editor.TextEditorModel
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val SWITCH = "android.auto_capitalize"
private const val SENTENCES = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutoCapitalizeServiceTest {
    private fun choose(on: Boolean = true, english: Boolean = true) {
        settingsPreferences().edit().putBoolean(SWITCH, on).putBoolean("english_mode", english).commit()
    }

    private fun TextEditorModel.settled(): String {
        settle()
        return text
    }

    private fun typed(type: Int, text: String = "hi", initial: String = ""): String {
        val field = TextEditorModel(Framework.DIRECT, type)
        if (initial.isNotEmpty()) {
            field.replace(initial)
            field.tap(initial.length)
        }
        val keyboard = ServiceHarness(field)
        text.split(' ').forEachIndexed { index, word ->
            if (index > 0) keyboard.press(KeyAction.Space)
            keyboard.type(word)
        }
        keyboard.press(KeyAction.Space)
        val written = field.settled()
        keyboard.retire()
        return written.trimEnd()
    }

    @Test
    fun isOffUntilSwitchedOn() {
        choose(on = false)
        assertEquals("hi", typed(SENTENCES))
    }

    @Test
    fun capitalisesOnlyTheStartOfASentence() {
        choose()
        assertEquals("Hi there", typed(SENTENCES, "hi there"))
        assertEquals("Done. Hi", typed(SENTENCES, initial = "Done. "))
        assertEquals("and hi", typed(SENTENCES, initial = "and "))
    }

    @Test
    fun followsWhatTheFieldAsksFor() {
        choose()
        assertEquals("hi", typed(InputType.TYPE_CLASS_TEXT))
        assertEquals("Hi There", typed(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, "hi there"))
        assertEquals("HI", typed(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS))
    }

    @Test
    fun passwordAndAddressFieldsStayAsTyped() {
        choose()
        listOf(
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        ).forEach { assertEquals("variation $it", "hi", typed(SENTENCES or it)) }
    }

    @Test
    fun shiftPressedByTheUserWinsOverTheAutomaticCapital() {
        choose()
        val field = TextEditorModel(Framework.DIRECT, SENTENCES)
        val keyboard = ServiceHarness(field)
        keyboard.press(KeyAction.Shift)
        keyboard.type("hi")
        keyboard.press(KeyAction.Space)
        keyboard.press(KeyAction.Punctuation('.'))
        keyboard.press(KeyAction.Space)
        keyboard.type("yo")
        keyboard.press(KeyAction.Space)
        val words = field.settled().filter { it.isLetter() }
        assertEquals("hiYo", words)
    }

    @Test
    fun chineseTypingIsNotTouched() {
        choose(english = false)
        val field = TextEditorModel(Framework.DIRECT, SENTENCES)
        val keyboard = ServiceHarness(field)
        keyboard.type("nihao")
        assertEquals("nihao", keyboard.engine.raw())
    }
}
