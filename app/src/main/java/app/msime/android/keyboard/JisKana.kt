/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

object JisKana {
    private const val RO_KEY = 89
    private const val YEN_KEY = 124
    private const val BACKSLASH_KEY = 43

    private val PLAIN_ROWS = listOf(2 to "ぬふあうえおやゆよわほへ", 16 to "たていすかんなにらせ゛゜", 30 to "ちとしはきくまのりれけ", 44 to "つさそひこみもねるめ")

    private val SHIFTED = mapOf(
        4 to 'ぁ', 5 to 'ぅ', 6 to 'ぇ', 7 to 'ぉ', 8 to 'ゃ', 9 to 'ゅ', 10 to 'ょ', 11 to 'を', 18 to 'ぃ', 44 to 'っ',
        27 to '「', 51 to '、', 52 to '。', 53 to '・', BACKSLASH_KEY to '」'
    )

    private val ASCII_MARKS = mapOf('「' to '[', '」' to ']', '、' to ',', '。' to '.', '・' to '/')

    private val PLAIN: Map<Int, Char> = PLAIN_ROWS.flatMap { (first, kana) ->
        kana.mapIndexed { index, char -> first + index to char }
    }.toMap() + mapOf(BACKSLASH_KEY to 'む', RO_KEY to 'ろ', YEN_KEY to 'ー')

    fun face(scanCode: Int, shift: Boolean): Char? = (if (shift) SHIFTED[scanCode] else null) ?: PLAIN[scanCode]

    fun key(scanCode: Int, shift: Boolean): Char? = face(scanCode, shift)?.takeIf { it !in ASCII_MARKS }

    fun mark(scanCode: Int, shift: Boolean): Char? = face(scanCode, shift)?.let(::asciiMark)

    fun asciiMark(face: Char): Char? = ASCII_MARKS[face]
}
