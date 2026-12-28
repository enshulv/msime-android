/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import app.msime.android.editor.Editors
import app.msime.android.editor.TextEditorModel
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val SPACE_TO_ENGLISH = "input.smart_punctuation_space_to_english"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PunctuationServiceTest {
    private fun setting(key: String, value: Any) {
        val editor = settingsPreferences().edit()
        if (value is Boolean) editor.putBoolean(key, value) else editor.putString(key, value as String)
        editor.commit()
    }

    private fun harness(field: TextEditorModel, inputType: Int = InputType.TYPE_CLASS_TEXT) =
        ServiceHarness(inputType, field)

    private fun ServiceHarness.keys(keys: String) = keys.forEach {
        when {
            it == ' ' -> press(KeyAction.Space)
            it == '\b' -> press(KeyAction.Delete)
            it.isLetter() -> press(KeyAction.Letter(it))
            it.isDigit() -> press(KeyAction.Digit(it), KeyboardLayouts.ACTION_SWIPE_UP)
            else -> press(KeyAction.Punctuation(it))
        }
    }

    @Test
    fun punctuationWhileComposingCommitsTheCandidateThenTheMark() {
        val field = Editors.direct()
        harness(field).keys("nihao,")
        assertEquals("你好，|", field.marked)
    }

    @Test
    fun aPairLeavesTheCursorInsideAndItsClosingKeyStepsOver() {
        val field = Editors.direct()
        val keyboard = harness(field)
        keyboard.keys("(")
        assertEquals("（|）", field.marked)
        keyboard.keys("nihao )")
        assertEquals("（你好）|", field.marked)
    }

    @Test
    fun quoteKeysOpenAPairAndThenStepOverIt() {
        val field = Editors.direct()
        val keyboard = harness(field)
        keyboard.keys("\"\"")
        assertEquals("“”|", field.marked)
        keyboard.keys("\"")
        assertEquals("“”“|”", field.marked)
    }

    @Test
    fun aClosingKeyAfterTheCursorLeftThePairInserts() {
        val field = Editors.direct("好")
        val keyboard = harness(field)
        keyboard.keys("(")
        keyboard.tapAt(0)
        keyboard.keys(")")
        assertEquals("）|好（）", field.marked)
    }

    @Test
    fun aSpaceAfterAMarkRewritesItAndTheSameKeyBringsItBack() {
        setting(SPACE_TO_ENGLISH, true)
        setting("input.smart_punctuation_repeat_to_chinese", true)
        val field = Editors.direct()
        val keyboard = harness(field)
        keyboard.keys("nihao, ")
        assertEquals("你好,|", field.marked)
        keyboard.keys(",")
        assertEquals("你好，|", field.marked)
    }

    @Test
    fun aKeyBetweenTheMarkAndTheSpaceKeepsTheMark() {
        val field = Editors.direct()
        harness(field).keys(",1\b ")
        assertEquals("， |", field.marked)
    }

    @Test
    fun aDigitBeforeTheKeyGivesTheEnglishMark() {
        setting("input.smart_punctuation_direct_digit", true)
        val field = Editors.direct()
        harness(field).keys("3.14")
        assertEquals("3.14|", field.marked)
    }

    @Test
    fun turningSmartPunctuationOffKeepsTheSpaceAPlainSpace() {
        setting("input.smart_punctuation", false)
        val field = Editors.direct()
        harness(field).keys(", ")
        assertEquals("， |", field.marked)
    }

    @Test
    fun aPasswordFieldKeepsWhatWasTyped() {
        val field = Editors.direct()
        val inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        harness(field, inputType).keys("a1,( )\"")
        assertEquals("a1,( )\"|", field.marked)
    }

    @Test
    fun webAddressAndMailFieldsKeepWhatWasTyped() {
        setting("opt_full_width", true)
        setting("input.chinese_ascii_spacing", true)
        for (variation in listOf(
            InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        )) {
            val field = Editors.direct("中")
            harness(field, InputType.TYPE_CLASS_TEXT or variation).keys("1.( )")
            assertEquals("中1.( )|", field.marked)
        }
    }

    @Test
    fun aFieldWithoutSuggestionsIsNeverRewritten() {
        setting("input.smart_punctuation_direct_digit", true)
        setting("input.chinese_ascii_spacing", true)
        val field = Editors.direct("abc")
        harness(field, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).keys("nihao 3. ")
        assertEquals("abc你好3。 |", field.marked)
    }

    @Test
    fun composedChineseIsSpacedFromTheLatinTextAroundIt() {
        setting("input.chinese_ascii_spacing", true)
        val field = Editors.direct("abcdef", 3)
        harness(field).keys("nihao ")
        assertEquals("abc 你好 |def", field.marked)
    }

    @Test
    fun typedSymbolsFollowFullWidth() {
        setting("opt_full_width", true)
        val field = Editors.direct()
        val keyboard = harness(field)
        keyboard.keys("1")
        keyboard.press(KeyAction.Literal("@"))
        assertEquals("１＠|", field.marked)
    }

    @Test
    fun movingTheCursorLeavesTheSpellingByDefault() {
        val field = Editors.direct("好")
        val keyboard = harness(field)
        keyboard.keys("ni")
        keyboard.tapAt(0)
        assertEquals("|好ni", field.marked)
        assertEquals(false, keyboard.engine.composing())
    }

    @Test
    fun leavingCanDiscardTheSpellingButKeepsWhatWasChosen() {
        setting("input.discard_spelling_on_blur", true)
        val field = Editors.direct("好")
        val keyboard = harness(field)
        keyboard.keys("ni")
        keyboard.service.onFinishInputView(false)
        assertEquals("好|", field.marked)
        assertEquals(false, keyboard.engine.composing())
    }

    @Test
    fun aHardwareKeyFollowsTheSameRulesUnlessItIsLiteral() {
        val field = Editors.direct()
        val keyboard = harness(field)
        keyboard.keys("nihao")
        keyboard.input.hardwarePunctuation('(', false, 0)
        keyboard.input.hardwarePunctuation(',', true, 0)
        assertEquals("你好（,|）", field.marked)
    }
}
