/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.keyboard.KeyboardLayouts.Key

object SearchKeyboardRows {
    private const val EDGE = 55f / 35f
    private const val SPACE = 5f
    private const val NARROW_SPACE = 2f

    fun letters(semicolon: Boolean): List<List<Key>> {
        val typing = (if (semicolon) KeyboardLayouts.qwertySemicolon() else KeyboardLayouts.qwerty()).dropLast(1)
        return typing + listOf(
            listOf(
                Key.fn("?123", KeyAction.NumberPage, EDGE),
                symbol(","),
                space(SPACE + 1f),
                symbol("."),
                enter()
            )
        )
    }

    fun numbers(): List<List<Key>> = listOf(
        "1234567890".map { symbol(it.toString()) },
        "-/:;()<>=#".map { symbol(it.toString()) },
        listOf(Key("^", KeyAction.Literal("^"), EDGE, false)) + ".,\\?!'|".map { symbol(it.toString()) } +
            Key.icon("delete", KeyAction.Delete, EDGE, true),
        listOf(Key.fn("ABC", KeyAction.ModeLetters, EDGE), symbol("+"), symbol("*"), space(NARROW_SPACE)) +
            listOf(symbol("_"), symbol("~"), symbol("%"), enter())
    )

    private fun symbol(text: String) = Key(text, KeyAction.Literal(text))

    private fun space(weight: Float) = Key("", KeyAction.Space, weight, false)

    private fun enter() = Key.icon("enter", KeyAction.Enter, EDGE, false)
}
