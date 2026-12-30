/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.editor

import android.view.KeyEvent
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.SurroundingText

class RemoteConnection(target: InputConnection, private val wire: Wire) : InputConnectionWrapper(target, true) {
    interface Wire {
        fun write(call: String, apply: () -> Unit)

        fun read()

        fun key(event: KeyEvent)

        fun batch(opened: Boolean)

        val readable: Boolean get() = true
    }

    private fun queued(call: String, apply: () -> Unit): Boolean {
        wire.write(call, apply)
        return true
    }

    override fun commitText(text: CharSequence, newCursorPosition: Int): Boolean {
        val typed = text.toString()
        return queued("commitText $typed $newCursorPosition") { super.commitText(typed, newCursorPosition) }
    }

    override fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
        val typed = text.toString()
        return queued("setComposingText $typed $newCursorPosition") {
            super.setComposingText(typed, newCursorPosition)
        }
    }

    override fun setComposingRegion(start: Int, end: Int): Boolean =
        queued("setComposingRegion $start $end") { super.setComposingRegion(start, end) }

    override fun finishComposingText(): Boolean = queued("finishComposingText") { super.finishComposingText() }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
        queued("deleteSurroundingText $beforeLength $afterLength") {
            super.deleteSurroundingText(beforeLength, afterLength)
        }

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
        queued("deleteSurroundingTextInCodePoints $beforeLength $afterLength") {
            super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
        }

    override fun setSelection(start: Int, end: Int): Boolean =
        queued("setSelection $start $end") { super.setSelection(start, end) }

    override fun commitCorrection(correctionInfo: CorrectionInfo): Boolean =
        queued("commitCorrection") { super.commitCorrection(correctionInfo) }

    override fun performEditorAction(editorAction: Int): Boolean =
        queued("performEditorAction $editorAction") { super.performEditorAction(editorAction) }

    override fun performContextMenuAction(id: Int): Boolean =
        queued("performContextMenuAction $id") { super.performContextMenuAction(id) }

    override fun sendKeyEvent(event: KeyEvent): Boolean {
        wire.key(event)
        return true
    }

    override fun beginBatchEdit(): Boolean {
        wire.batch(true)
        return true
    }

    override fun endBatchEdit(): Boolean {
        wire.batch(false)
        return true
    }

    override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? {
        wire.read()
        if (!wire.readable) return null
        return super.getTextBeforeCursor(n, flags)
    }

    override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? {
        wire.read()
        if (!wire.readable) return null
        return super.getTextAfterCursor(n, flags)
    }

    override fun getSelectedText(flags: Int): CharSequence? {
        wire.read()
        if (!wire.readable) return null
        return super.getSelectedText(flags)
    }

    override fun getCursorCapsMode(reqModes: Int): Int {
        wire.read()
        if (!wire.readable) return 0
        return super.getCursorCapsMode(reqModes)
    }

    override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
        wire.read()
        if (!wire.readable) return null
        return super.getSurroundingText(beforeLength, afterLength, flags)
    }

    override fun getExtractedText(request: ExtractedTextRequest, flags: Int): ExtractedText? {
        wire.read()
        if (!wire.readable) return null
        return super.getExtractedText(request, flags)
    }
}
