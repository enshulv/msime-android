/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

object PunctuationMarks {
    val BUBBLE = listOf('?', '!', ',', '\\', ':', ';', '^', '_', '"', '(', ')')

    val COMMA = listOf(',', '.', '?', '!', '\\', ';', ':')

    val JAPANESE = listOf('?', '!', '[', ']', '/', '~')

    private val JAPANESE_FACES = mapOf('?' to "？", '!' to "！", '[' to "「", ']' to "」", '/' to "・", '~' to "〜")

    fun japaneseFace(mark: Char): String = JAPANESE_FACES[mark] ?: mark.toString()

    private val BUBBLE_ONLY_FACES = mapOf('^' to "……", '_' to "——", '`' to "·", '"' to "“”")

    fun face(mark: Char, chinese: Boolean): String =
        if (chinese) BUBBLE_ONLY_FACES[mark] ?: ChineseMarks.face(mark.toString()) else mark.toString()
}
