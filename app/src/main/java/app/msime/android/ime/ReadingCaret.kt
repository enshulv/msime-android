/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

fun caretForReadingTap(reading: String, offset: Int, spelled: String): Int {
    val keys = reading.take(offset.coerceAtLeast(0)).substringBefore('|').count { it != '\'' }
    var passed = 0
    var caret = 0
    while (caret < spelled.length && passed < keys) {
        if (spelled[caret] != '\'') passed++
        caret++
    }
    return caret
}

fun readingOffsetForCaret(reading: String, spelled: String, caret: Int): Int {
    val keys = spelled.take(caret.coerceAtLeast(0)).count { it != '\'' }
    var passed = 0
    var offset = 0
    while (offset < reading.length && passed < keys) {
        if (reading[offset] != '\'') passed++
        offset++
    }
    return offset
}

class LockedReading(val syllables: List<String>, val end: Int)

fun lockedReading(picked: List<String>, reading: String): LockedReading {
    val segments = Regex("[^' ]+").findAll(reading).toList()
    fun matching(from: Int) = picked.drop(from).zip(segments).takeWhile { (syllable, at) -> syllable == at.value }.size
    val from = picked.indices.firstOrNull { matching(it) > 0 } ?: return LockedReading(emptyList(), 0)
    val count = matching(from)
    return LockedReading(picked.subList(from, from + count), segments[count - 1].range.last + 1)
}
