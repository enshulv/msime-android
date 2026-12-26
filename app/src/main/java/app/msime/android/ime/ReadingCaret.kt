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
