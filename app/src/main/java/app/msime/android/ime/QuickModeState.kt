/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

enum class ModeKeyboard { LETTERS, DATE_TIME, NUMBERS }

class QuickModeState {
    private var fromMenu: Char? = null
    private var letters = false

    fun enteredFromMenu(mode: Char) {
        fromMenu = mode
    }

    fun showLetters() {
        letters = true
    }

    fun keyboard(mode: Char?, preedit: String): ModeKeyboard? {
        if (mode == null) {
            fromMenu = null
            letters = false
            return null
        }
        return when (mode) {
            'T' -> timeKeyboard(preedit)
            'V' -> if (fromMenu == 'V') ModeKeyboard.NUMBERS else null
            else -> ModeKeyboard.LETTERS
        }
    }

    private fun timeKeyboard(preedit: String): ModeKeyboard {
        val typingWords = letters || preedit.drop(1).any { it.isLetter() }
        return if (typingWords) ModeKeyboard.LETTERS else ModeKeyboard.DATE_TIME
    }

    companion object {
        private const val CODE_HINTS = "0123456789+-*/%^().:"
        private const val NUMBER_MODES = "TV"

        fun codeFor(mode: Char?, hint: String): Char? {
            if (mode == null || mode !in NUMBER_MODES) return null
            return hint.singleOrNull()?.takeIf { it in CODE_HINTS }
        }
    }
}
