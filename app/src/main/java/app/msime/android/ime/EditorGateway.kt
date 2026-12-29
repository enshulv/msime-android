/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.icu.text.BreakIterator
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection

private const val SPELLING_SEPARATORS = "' "

class EditorGateway(
    private val connection: () -> InputConnection?,
    private val info: () -> EditorInfo?,
    private val onCommitted: (String) -> Unit = {}
) {
    private var composingLength = 0
    private var composed = ""
    private var composedInto: InputConnection? = null
    private var written: String? = null
    private var surroundings: Pair<String, String>? = null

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

    fun replaceBefore(count: Int, text: String): Boolean {
        val target = connection() ?: return false
        target.beginBatchEdit()
        target.deleteSurroundingText(count, 0)
        val committed = commit(text)
        target.endBatchEdit()
        return committed
    }

    fun wantsCapital(composing: Boolean): Boolean {
        val type = inputType
        if (!EditorTraits.takesAutoCapital(type)) return false
        if (composing) return type and InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS != 0
        return (connection()?.getCursorCapsMode(type) ?: 0) != 0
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

    fun selected(): String = connection()?.getSelectedText(0)?.toString().orEmpty()

    fun deleteAround(before: Int, after: Int) {
        written = null
        connection()?.deleteSurroundingText(before, after)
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

    fun settleComposing() {
        if (composingHere) discardComposing()
        composingLength = 0
    }

    fun respell(letters: String, selection: IntRange?, composingStart: Int): Boolean {
        val target = connection()?.takeIf { composingHere } ?: return false
        if (letters.isEmpty()) return false
        if (letters == composed) return true
        target.beginBatchEdit()
        val placed = if (selection == null) {
            respellBeforeCursor(target, letters)
        } else {
            respellAt(target, letters, selection, composingStart)
            true
        }
        target.endBatchEdit()
        return placed
    }

    private fun respellBeforeCursor(target: InputConnection, letters: String): Boolean {
        target.finishComposingText()
        val before = target.getTextBeforeCursor(composed.length, 0)?.toString()
        if (before != null && !before.equals(composed, ignoreCase = true)) return false
        target.deleteSurroundingText(composed.length, 0)
        target.commitText(letters, 1)
        return true
    }

    fun holds(text: String): Boolean {
        val target = connection() ?: return false
        val around = target.getTextBeforeCursor(HELD_WINDOW, 0)?.toString().orEmpty() +
            target.getTextAfterCursor(HELD_WINDOW, 0)?.toString().orEmpty()
        return text in around
    }

    fun blank(): Boolean {
        val target = connection() ?: return false
        return target.getTextBeforeCursor(1, 0)?.isEmpty() == true &&
            target.getTextAfterCursor(1, 0)?.isEmpty() == true &&
            target.getSelectedText(0).isNullOrEmpty()
    }

    fun rememberSurroundings() {
        surroundings = around(composed.length)
    }

    fun takenAway(picked: String): Boolean = blank() ||
        (!holds(picked) && surroundings.let { it != null && around(0).let { now -> now != null && now != it } })

    private fun around(composing: Int): Pair<String, String>? {
        val target = connection() ?: return null
        val before = target.getTextBeforeCursor(HELD_WINDOW, 0) ?: return null
        val after = target.getTextAfterCursor(SURROUNDING_WINDOW, 0) ?: return null
        return before.toString().dropLast(composing).takeLast(SURROUNDING_WINDOW) to after.toString()
    }

    fun kept(text: String) {
        written = text
        onCommitted(text)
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

    fun hasTextBefore(): Boolean {
        val target = connection() ?: return false
        return !target.getTextBeforeCursor(1, 0).isNullOrEmpty() || !target.getSelectedText(0).isNullOrEmpty()
    }

    fun clearBefore(): Wiped {
        written = null
        val target = connection() ?: return Wiped(false, null)
        composingLength = 0
        target.beginBatchEdit()
        target.finishComposingText()
        val selected = target.getSelectedText(0)?.toString().orEmpty()
        if (selected.isNotEmpty()) target.commitText("", 1)
        val before = ArrayList<String>()
        var kept = utf8Size(selected)
        for (round in 0 until CLEAR_ROUNDS) {
            val left = target.getTextBeforeCursor(CLEAR_CHUNK, 0)?.toString().orEmpty()
            if (left.isEmpty() || !target.deleteSurroundingText(left.length, 0)) break
            kept += utf8Size(left)
            if (kept <= RECOVERABLE_BYTES) before.add(left)
        }
        target.endBatchEdit()
        val emptied = !hasTextBefore()
        if (!emptied || kept == 0 || kept > RECOVERABLE_BYTES) return Wiped(emptied, null)
        return Wiped(true, Cleared.Text(before.asReversed().joinToString(""), selected, following(target)))
    }

    fun stillWhereCleared(removed: Cleared.Text): Boolean {
        val target = connection() ?: return false
        return !hasTextBefore() && following(target) == removed.following
    }

    private fun following(target: InputConnection): String =
        target.getTextAfterCursor(PUT_BACK_WINDOW, 0)?.toString().orEmpty()

    fun putBack(removed: Cleared.Text): Boolean {
        val target = connection() ?: return false
        written = null
        val start = removed.before.length
        target.beginBatchEdit()
        val accepted = target.commitText(removed.before + removed.selected, 1)
        if (accepted) target.setSelection(start, start + removed.selected.length)
        target.endBatchEdit()
        return accepted && arrived(target, removed)
    }

    private fun arrived(target: InputConnection, removed: Cleared.Text): Boolean {
        val before = removed.before.takeLast(PUT_BACK_WINDOW)
        return target.getTextBeforeCursor(before.length, 0)?.toString().orEmpty() == before &&
            following(target) == removed.following &&
            target.getSelectedText(0)?.toString().orEmpty() == removed.selected
    }

    private fun utf8Size(text: String): Int = text.toByteArray(Charsets.UTF_8).size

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
        const val CLEAR_CHUNK = 4096
        const val CLEAR_ROUNDS = 256
        const val RECOVERABLE_BYTES = 200_000
        const val PUT_BACK_WINDOW = 512
        const val HELD_WINDOW = 512
        const val SURROUNDING_WINDOW = 256
    }
}
