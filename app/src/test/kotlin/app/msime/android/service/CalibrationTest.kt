/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import app.msime.android.editor.EditorModel
import app.msime.android.editor.Editors
import app.msime.android.editor.TextEditorModel
import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val GRIN = "\uD83D\uDE00"
private val NIHAO = listOf(
    KeyEvent.KEYCODE_N,
    KeyEvent.KEYCODE_I,
    KeyEvent.KEYCODE_H,
    KeyEvent.KEYCODE_A,
    KeyEvent.KEYCODE_O,
    KeyEvent.KEYCODE_SPACE
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CalibrationTest {
    private fun ServiceHarness.softType(editor: EditorModel, keys: String) = keys.forEach {
        press(KeyAction.Letter(it))
        editor.settle()
    }

    private fun ServiceHarness.softPress(editor: EditorModel, key: KeyAction) {
        press(key)
        editor.settle()
    }

    private fun typeInsideAPair(editor: TextEditorModel) {
        settingsPreferences().edit().putBoolean("opt_paired_punctuation", true).commit()
        ServiceHarness(editor)
        editor.shifted(KeyEvent.KEYCODE_9)
        assertEquals(editor.journal.joinToString("\n"), "（）", editor.text)
        NIHAO.forEach {
            editor.hardware(it)
            editor.settle()
        }
    }

    @Test
    fun aSystemFieldKeepsBothBracketsAroundWhatIsTypedBetween() {
        val editor = Editors.plain()

        typeInsideAPair(editor)

        assertEquals(editor.journal.joinToString("\n"), "（你好）", editor.text)
    }

    @Test
    fun aScriptClearingAWebFieldLeavesNoOldPinyinBehind() {
        val editor = Editors.web()
        val keyboard = ServiceHarness(editor)
        keyboard.softType(editor, "ni")
        assertEquals("ni", editor.text.filter { it.isLetter() })

        editor.replace("")
        editor.settle()
        keyboard.softType(editor, "h")

        assertEquals(editor.journal.joinToString("\n"), "h", editor.text.filter { it.isLetter() })
    }

    @Test
    fun inlineCompletionKeepsTheComposition() {
        val editor = Editors.addressBar()
        val keyboard = ServiceHarness(editor)

        keyboard.softType(editor, "n")
        assertEquals("nxample.com", editor.text)
        keyboard.softType(editor, "i")

        assertEquals(editor.journal.joinToString("\n"), "ni", editor.composing)
    }

    private fun enterAfterNihao(action: Int): TextEditorModel {
        val editor = Editors.multiline(action)
        val keyboard = ServiceHarness(editor)
        keyboard.softType(editor, "nihao")
        keyboard.softPress(editor, KeyAction.Space)
        keyboard.softPress(editor, KeyAction.Enter)
        return editor
    }

    @Test
    fun aMultilineSendFieldBreaksTheLine() {
        val editor = enterAfterNihao(EditorInfo.IME_ACTION_SEND)

        assertEquals(editor.journal.joinToString("\n"), "你好\n", editor.text)
    }

    @Test
    fun aMultilineFieldWithoutADeclaredActionBreaksTheLine() {
        val editor = enterAfterNihao(EditorInfo.IME_ACTION_UNSPECIFIED)

        assertEquals(editor.journal.joinToString("\n"), "你好\n", editor.text)
    }

    @Test
    fun aMultilineFieldWithoutAnActionBreaksTheLine() {
        val editor = enterAfterNihao(EditorInfo.IME_ACTION_NONE)

        assertEquals("你好\n", editor.text)
    }

    private fun deleteOneOfTwoEmoji(editor: TextEditorModel) {
        val keyboard = ServiceHarness(editor)
        repeat(2) {
            keyboard.input.commit(GRIN)
            editor.settle()
        }
        assertEquals(GRIN + GRIN, editor.text)

        keyboard.softPress(editor, KeyAction.Delete)

        assertEquals(editor.journal.joinToString("\n"), GRIN, editor.text)
    }

    @Test
    fun deleteTakesAWholeEmojiInASystemField() = deleteOneOfTwoEmoji(Editors.plain())

    @Test
    fun deleteTakesAWholeEmojiInAWebField() = deleteOneOfTwoEmoji(Editors.web())

    @Test
    fun deleteRemovesTheLastCharacterInATerminal() {
        val editor = Editors.terminal()
        val keyboard = ServiceHarness(editor)
        keyboard.softType(editor, "nihao")
        keyboard.softPress(editor, KeyAction.Space)
        assertEquals("你好", editor.text)

        keyboard.softPress(editor, KeyAction.Delete)

        assertEquals(editor.journal.joinToString("\n"), "你", editor.text)
    }
}
