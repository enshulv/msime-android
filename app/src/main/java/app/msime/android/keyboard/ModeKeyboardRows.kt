/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.keyboard.KeyboardLayouts.Key

object ModeKeyboardRows {
    fun dateTime(): List<List<Key>> = listOf(
        listOf(code("1"), code("2"), code("3")),
        listOf(code("4"), code("5"), code("6")),
        listOf(code("7"), code("8"), code("9")),
        listOf(Key.fn("字母", KeyAction.ModeLetters, 1f), code("0"), delete()),
        listOf(code("/"), code(":"), space(), enter())
    )

    fun numbers(): List<List<Key>> = listOf(
        listOf(code("1"), code("2"), code("3"), code("+")),
        listOf(code("4"), code("5"), code("6"), code("-")),
        listOf(code("7"), code("8"), code("9"), code("*")),
        listOf(code("("), code("0"), code(")"), code("/")),
        listOf(code("."), code("%"), code("^"), Key("￥", KeyAction.Code('$')), delete()),
        listOf(space(), enter())
    )

    private fun code(label: String) = Key(label, KeyAction.Code(label.single()))

    private fun space() = Key("空格", KeyAction.Space, 2f, false)

    private fun delete() = Key.icon("delete", KeyAction.Delete, 1f, true)

    private fun enter() = Key.icon("enter", KeyAction.Enter, 1f, false)
}
