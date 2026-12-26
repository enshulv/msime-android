/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.editor

import android.text.InputType
import android.text.Selection
import android.text.Spanned
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo

private const val TEXT = InputType.TYPE_CLASS_TEXT
private const val MULTILINE = InputType.TYPE_TEXT_FLAG_MULTI_LINE
private const val WRITE_BACK_DELAY = 16L

object Editors {
    fun direct(initial: String = "", at: Int = initial.length) =
        TextEditorModel(Framework.DIRECT, TEXT or MULTILINE).also {
            it.info.inputType = TEXT
            it.replace(initial)
            it.tap(at)
        }

    fun unreadable() = direct().also { it.readable = false }

    fun plain() = TextEditorModel(Framework.SYSTEM, TEXT)

    fun multiline(action: Int = EditorInfo.IME_ACTION_NONE) =
        TextEditorModel(Framework.SYSTEM, TEXT or MULTILINE, action)

    fun chat() = multiline(EditorInfo.IME_ACTION_SEND).also { it.sendsOnAction = true }

    fun limited(length: Int) = TextEditorModel(Framework.SYSTEM, TEXT, maxLength = length)

    fun web() = TextEditorModel(
        Framework.WEB,
        TEXT or MULTILINE or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
        EditorInfo.IME_ACTION_NONE
    )

    fun addressBar(remembered: String = "xample.com") =
        TextEditorModel(Framework.SYSTEM, TEXT or InputType.TYPE_TEXT_VARIATION_URI, EditorInfo.IME_ACTION_GO)
            .also {
                it.asciiOnly = true
                completeInline(it, remembered)
            }

    fun compose(accept: (String) -> String = { it }) = controlled(Framework.COMPOSE, accept)

    fun flutter(accept: (String) -> String = { it }) = controlled(Framework.FLUTTER, accept)

    fun reactNative(accept: (String) -> String = { it }) = controlled(Framework.REACT_NATIVE, accept)

    fun terminal() = TerminalModel()

    fun sluggish() = TextEditorModel(Framework.SLUGGISH, TEXT)

    val named: Map<String, () -> EditorModel> = linkedMapOf(
        "system" to ::plain,
        "multiline" to { multiline() },
        "chat" to ::chat,
        "web" to ::web,
        "address" to { addressBar() },
        "compose" to { compose() },
        "flutter" to { flutter() },
        "react-native" to { reactNative() },
        "sluggish" to ::sluggish,
        "terminal" to ::terminal
    )

    private fun controlled(framework: Framework, accept: (String) -> String): TextEditorModel {
        val editor = TextEditorModel(framework, TEXT)
        editor.onChange {
            val seen = editor.text
            editor.later(WRITE_BACK_DELAY) {
                val wanted = accept(seen)
                if (editor.text == seen && wanted != seen) editor.replace(wanted)
            }
        }
        return editor
    }

    private fun completeInline(editor: TextEditorModel, remembered: String) {
        val suggestion = InlineSuggestion()
        var typed = ""
        editor.onChange {
            editor.later(0) {
                val text = editor.document
                val start = text.getSpanStart(suggestion)
                val kept = if (start < 0) text.toString() else text.substring(0, start)
                if (kept == typed) return@later
                typed = kept
                if (start >= 0) {
                    val end = text.getSpanEnd(suggestion)
                    text.removeSpan(suggestion)
                    text.delete(start, end)
                }
                val end = BaseInputConnection.getComposingSpanEnd(text)
                if (end <= 0 || end != text.length) return@later
                text.append(remembered)
                text.setSpan(suggestion, end, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                Selection.setSelection(text, end, text.length)
            }
        }
    }
}
