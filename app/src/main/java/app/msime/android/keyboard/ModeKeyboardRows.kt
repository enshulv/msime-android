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
        listOf(letters(), code("0"), delete()),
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

    fun numberPage(): List<List<Key>> = listOf(
        "1234567890".map { literal(it.toString()) },
        listOf(literal("-"), literal("/"), mark(':'), mark(';'), mark('('), mark(')'), mark('$'), literal("@")) +
            listOf(mark('"'), literal("#")),
        listOf(KeyboardLayouts.symbolsKey(1.5f), mark('.'), mark(','), mark('\\'), mark('?'), mark('!')) +
            listOf(direct("."), Key.icon("delete", KeyAction.Delete, 1.5f, true)),
        listOf(
            letters(1.2f),
            Key.fn("123", KeyAction.NumberGrid, 1f),
            literal("+"),
            space(2.6f),
            literal("="),
            literal("%"),
            Key.fn("", KeyAction.SymbolLock, 1f),
            Key.icon("enter", KeyAction.Enter, 1.2f, false)
        )
    )

    fun numberGrid(): List<List<Key>> = listOf(
        listOf(direct("1"), direct("2"), direct("3"), Key.icon("delete", KeyAction.Delete, GRID_SIDE_WEIGHT, true)),
        listOf(direct("4"), direct("5"), direct("6"), side(".")),
        listOf(direct("7"), direct("8"), direct("9"), side("@")),
        listOf(
            KeyboardLayouts.symbolsKey(1f),
            Key.fn("", KeyAction.ModeLetters, 1f),
            direct("0"),
            space(1.2f),
            enter()
        )
    )

    private fun side(label: String) = Key(label, "", KeyAction.Direct(label.single()), GRID_SIDE_WEIGHT, true)

    fun fieldNumber(): List<List<Key>> = listOf(
        listOf(direct("1"), direct("2"), direct("3"), delete()),
        listOf(direct("4"), direct("5"), direct("6"), direct("-")),
        listOf(direct("7"), direct("8"), direct("9"), space(1f)),
        listOf(letters(), direct("0"), direct("."), enter())
    )

    fun fieldPhone(): List<List<Key>> = sided("+", "*", "#")

    fun fieldDateTime(): List<List<Key>> = sided("/", ":", ",")

    private fun sided(top: String, middle: String, low: String): List<List<Key>> = listOf(
        listOf(direct(top), direct("1"), direct("2"), direct("3"), delete()),
        listOf(direct(middle), direct("4"), direct("5"), direct("6"), direct("-")),
        listOf(direct(low), direct("7"), direct("8"), direct("9"), space(1f)),
        listOf(letters(), direct("."), direct("0"), Key.icon("enter", KeyAction.Enter, 2f, false))
    )

    private fun code(label: String) = Key(label, KeyAction.Code(label.single()))

    private fun direct(label: String) = Key(label, KeyAction.Direct(label.single()))

    private fun literal(label: String) = Key(label, KeyAction.Literal(label))

    private fun mark(ascii: Char) = Key(ascii.toString(), KeyAction.Punctuation(ascii))

    private fun letters(weight: Float = 1f) = Key.fn("字母", KeyAction.ModeLetters, weight)

    private fun space(weight: Float = 2f) = Key("空格", KeyAction.Space, weight, false)

    private fun delete() = Key.icon("delete", KeyAction.Delete, 1f, true)

    private fun enter() = Key.icon("enter", KeyAction.Enter, 1f, false)

    private const val GRID_SIDE_WEIGHT = 0.8f
}
