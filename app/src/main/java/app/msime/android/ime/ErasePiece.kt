/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.icu.text.BreakIterator
import kotlin.math.roundToInt

private const val JOINERS = "'’_-"
private const val LIGHTEST_WORD = 2
private const val HEAVIEST_WORD = 4

data class ErasePiece(val length: Int, val weight: Int)

fun erasePieces(before: String): List<ErasePiece> {
    val characters = BreakIterator.getCharacterInstance().apply { setText(before) }
    val pieces = ArrayList<ErasePiece>()
    var end = before.length
    while (end > 0) {
        val word = wordStart(before, end)
        val start = word ?: characters.preceding(end)
        pieces.add(ErasePiece(end - start, if (word == null) 1 else weightOf(end - start)))
        end = start
    }
    return pieces
}

private fun wordStart(text: String, end: Int): Int? {
    var last = end
    while (last > 0 && text[last - 1] == ' ') last--
    var start = last
    while (start > 0) {
        val point = text.codePointBefore(start)
        if (!belongsToWord(point)) break
        start -= Character.charCount(point)
    }
    return start.takeIf { it < last }
}

private fun belongsToWord(point: Int): Boolean = Character.isDigit(point) ||
    (Character.isLetter(point) && Character.UnicodeScript.of(point) == Character.UnicodeScript.LATIN) ||
    (point < Char.MAX_VALUE.code && point.toChar() in JOINERS)

private fun weightOf(length: Int): Int =
    if (length == 1) 1 else (length / 2f).roundToInt().coerceIn(LIGHTEST_WORD, HEAVIEST_WORD)
