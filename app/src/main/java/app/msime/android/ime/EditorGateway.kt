/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.icu.text.BreakIterator
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

private const val SPELLING_SEPARATORS = "' "
private const val PROVING_LENGTH = 2

class EditorGateway(
    private val connection: () -> InputConnection?,
    private val info: () -> EditorInfo?,
    private val onCommitted: (String) -> Unit = {}
) {
    private var composingLength = 0
    private var composed = ""
    private var composedInto: InputConnection? = null
    private var written: String? = null
    private var readsBack: InputConnection? = null

    val composingHere: Boolean
        get() = composingLength > 0 && connection() === composedInto

    fun showsSpelling(spelling: String): Boolean =
        composingHere && spelling.isNotEmpty() && composed.filterNot { it in SPELLING_SEPARATORS } == spelling

    val connected: Boolean
        get() = connection() != null

    val inputType: Int
        get() = info()?.inputType ?: 0

    val policy: TextPolicy
        get() = EditorTraits.textPolicy(inputType)

    fun commit(text: String): Boolean {
        val target = connection() ?: return false
        target.commitText(text, 1)
        composingLength = 0
        written = text
        onCommitted(text)
        return true
    }

    fun commitPair(opening: String, closing: String): Boolean {
        val target = connection() ?: return false
        target.beginBatchEdit()
        target.commitText(opening, 1)
        target.commitText(closing, 0)
        target.endBatchEdit()
        composingLength = 0
        written = opening
        onCommitted(opening + closing)
        return true
    }

    fun stepOver() {
        val target = connection() ?: return
        val closing = textAfter(1)
        if (closing.isNullOrEmpty()) return
        target.beginBatchEdit()
        target.deleteSurroundingText(0, closing.length)
        target.commitText(closing, 1)
        target.endBatchEdit()
        written = closing
    }

    fun paste(typedBefore: String, pasted: String) {
        val target = connection() ?: return
        target.commitText(typedBefore + pasted, 1)
        composingLength = 0
        written = pasted
        if (typedBefore.isNotEmpty()) onCommitted(typedBefore)
    }

    fun compose(preedit: String): Boolean {
        composingLength = preedit.length
        composed = preedit
        composedInto = connection()
        return composedInto?.setComposingText(preedit, 1) == true
    }

    fun discardComposing() {
        composingLength = 0
        connection()?.setComposingText("", 1)
    }

    fun preeditGone(): Boolean {
        val target = connection()?.takeIf { composingLength > 0 && it === composedInto } ?: return false
        val before = target.getTextBeforeCursor(composed.length, 0) ?: return false
        return !before.toString().equals(composed, ignoreCase = true)
    }

    fun compositionReported() {
        val target = connection()?.takeIf { composingLength > 0 && it === composedInto && it !== readsBack } ?: return
        if (composed.length < PROVING_LENGTH) return
        if (target.getTextBeforeCursor(composed.length, 0)?.toString().equals(composed, ignoreCase = true)) {
            readsBack = target
        }
    }

    fun emptiedUnderComposition(): Boolean {
        val target = connection()?.takeIf { composingLength > 0 && it === composedInto && it === readsBack }
            ?: return false
        return target.getTextBeforeCursor(1, 0)?.isEmpty() == true &&
            target.getTextAfterCursor(1, 0)?.isEmpty() == true &&
            target.getSelectedText(0).isNullOrEmpty()
    }

    fun probeState(what: String) = probe(
        "$what composed=[$composed] length=$composingLength readsBack=${connection() === readsBack} " +
            "same=${connection() === composedInto}",
        connection()
    )

    fun settleComposing() {
        if (composingHere) discardComposing()
        composingLength = 0
    }

    fun respell(letters: String, selection: IntRange?, composingStart: Int) {
        val target = connection()?.takeIf { composingHere } ?: return
        if (letters.isEmpty() || letters == composed) return
        target.beginBatchEdit()
        if (selection ==
            null
        ) {
            respellBeforeCursor(target, letters)
        } else {
            respellAt(target, letters, selection, composingStart)
        }
        target.endBatchEdit()
    }

    private fun respellBeforeCursor(target: InputConnection, letters: String) {
        target.finishComposingText()
        val before = target.getTextBeforeCursor(composed.length, 0)?.toString()
        if (before != null && !before.equals(composed, ignoreCase = true)) return
        target.deleteSurroundingText(composed.length, 0)
        target.commitText(letters, 1)
    }

    private fun respellAt(target: InputConnection, letters: String, selection: IntRange, composingStart: Int) {
        val grown = letters.length - composed.length
        val composingEnd = composingStart + composed.length
        fun moved(position: Int) = when {
            position <= composingStart -> position
            position >= composingEnd -> position + grown
            else -> minOf(position, composingStart + letters.length)
        }
        target.setComposingText(letters, 1)
        target.finishComposingText()
        target.setSelection(moved(selection.first), moved(selection.last))
    }

    fun finishComposing() {
        composingLength = 0
        connection()?.finishComposingText()
    }

    fun deleteBefore(count: Int = 1) {
        written = null
        connection()?.deleteSurroundingText(count, 0)
    }

    fun deleteCharacter(): Boolean {
        written = null
        val target = connection() ?: return false
        if (!target.getSelectedText(0).isNullOrEmpty()) return target.commitText("", 1)
        val length = lastCharacterLength(textBefore(CHARACTER_WINDOW).orEmpty())
        if (length > 0 && target.deleteSurroundingText(length, 0)) return true
        if (composingLength == 0) tap(KeyEvent.KEYCODE_DEL)
        return false
    }

    private fun lastCharacterLength(text: String): Int {
        if (text.isEmpty()) return 0
        val characters = BreakIterator.getCharacterInstance()
        characters.setText(text)
        characters.last()
        return text.length - characters.previous()
    }

    fun textBefore(count: Int): String? {
        val composing = composingLength
        return connection()?.getTextBeforeCursor(count + composing, 0)?.toString()?.dropLast(composing)
    }

    fun textAfter(count: Int): String? = connection()?.getTextAfterCursor(count, 0)?.toString()

    fun spaced(text: String): String = CjkSpacing.pad(text, textBefore(2) ?: written.orEmpty(), textAfter(2).orEmpty())

    fun forgetWritten() {
        written = null
    }

    fun committedBefore(characters: Int): String {
        val before = connection()?.getTextBeforeCursor(characters * 2 + composingLength, 0)?.toString().orEmpty()
        val committed = before.dropLast(composingLength)
        val kept = minOf(characters, committed.codePointCount(0, committed.length))
        return committed.substring(committed.offsetByCodePoints(committed.length, -kept))
    }

    fun cursor(): Int? = connection()?.getExtractedText(ExtractedTextRequest(), 0)
        ?.let { it.startOffset + it.selectionStart }

    fun moveLeft() = tap(KeyEvent.KEYCODE_DPAD_LEFT)

    fun moveRight() = tap(KeyEvent.KEYCODE_DPAD_RIGHT)

    fun enter() {
        written = null
        val target = connection() ?: return
        val action = EditorTraits.enterAction(info()?.imeOptions ?: EditorInfo.IME_ACTION_NONE)
        if (action != null) {
            target.performEditorAction(action)
        } else {
            tap(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun tap(code: Int) {
        written = null
        val target = connection() ?: return
        target.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        target.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private companion object {
        const val CHARACTER_WINDOW = 64
    }
}
