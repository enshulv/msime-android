/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.inputmethod.EditorInfo
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayout

private const val FOLLOWS_A_DIGIT = ".,:/-%"

class NumberPage : KeyboardFeature {
    private enum class Shown { LETTERS, SYMBOLS, DIGITS }

    private var shown = Shown.LETTERS
    private var afterDigit = false

    var locked = false
        private set

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) {
        if (!restarting) close()
    }

    override fun inputViewFinished() = close()

    fun open() = show(Shown.SYMBOLS)

    fun openDigits() = show(Shown.DIGITS)

    fun close() {
        show(Shown.LETTERS)
        locked = false
    }

    fun toggleLock() {
        locked = !locked
    }

    fun leavesAfter(action: KeyAction): Boolean {
        val symbol = when (action) {
            is KeyAction.Punctuation -> action.ascii.toString()
            is KeyAction.Literal -> action.text
            is KeyAction.Direct -> action.char.toString()
            else -> null
        }
        val followed = afterDigit
        afterDigit = symbol?.singleOrNull()?.isDigit() == true
        if (shown != Shown.SYMBOLS || locked || symbol == null || afterDigit) return false
        return !(followed && symbol in FOLLOWS_A_DIGIT)
    }

    fun over(letters: KeyboardLayout): KeyboardLayout = when (shown) {
        Shown.LETTERS -> letters
        Shown.SYMBOLS -> KeyboardLayout.NUMBER_PAGE.asTallAs(letters)
        Shown.DIGITS -> KeyboardLayout.NUMBER_GRID.asTallAs(letters)
    }

    private fun show(next: Shown) {
        if (next == shown) return
        shown = next
        afterDigit = false
    }
}
