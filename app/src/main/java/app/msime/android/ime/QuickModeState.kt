/*
 * SPDX-License-Identifier: GPL-3.0-only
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
        return when (QuickMode.of(mode)?.keyboard) {
            ModeKeyboardRule.DATE_TIME -> timeKeyboard(preedit)
            ModeKeyboardRule.NUMBERS_FROM_MENU -> if (fromMenu == mode) ModeKeyboard.NUMBERS else null
            ModeKeyboardRule.LETTERS, null -> ModeKeyboard.LETTERS
        }
    }

    private fun timeKeyboard(preedit: String): ModeKeyboard {
        val typingWords = letters || preedit.drop(1).any { it.isLetter() }
        return if (typingWords) ModeKeyboard.LETTERS else ModeKeyboard.DATE_TIME
    }

    companion object {
        private const val CODE_HINTS = "0123456789+-*/%^().:"
        private const val IDEOGRAPHIC_COMMA_KEY = "\\"

        fun codeFor(mode: Char?, hint: String): Char? {
            if (QuickMode.of(mode)?.hints != SwipedHints.CODE) return null
            if (hint == IDEOGRAPHIC_COMMA_KEY) return '.'
            return hint.singleOrNull()?.takeIf { it in CODE_HINTS }
        }
    }
}
