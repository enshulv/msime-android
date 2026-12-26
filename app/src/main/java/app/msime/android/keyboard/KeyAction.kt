/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

sealed interface KeyAction {
    data class Letter(val char: Char) : KeyAction

    data class Digit(val digit: Char) : KeyAction

    data class Punctuation(val ascii: Char, val pair: Boolean = true) : KeyAction

    data class Zhuyin(val code: Char) : KeyAction

    data class Literal(val text: String) : KeyAction

    data class Code(val char: Char) : KeyAction

    data object ModeLetters : KeyAction

    data object Space : KeyAction

    data object Delete : KeyAction

    data object Enter : KeyAction

    data object Shift : KeyAction

    data object Language : KeyAction

    data object Symbols : KeyAction
}
