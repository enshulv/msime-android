/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.keyboard.fullWidthOf

private const val MOST_PENDING = 16
private const val SAME_KEY_QUOTES = "\"'"

class PairedMarks {
    private val pending = ArrayList<String>()

    val awaiting: Boolean get() = pending.isNotEmpty()

    fun opened(closing: String) {
        pending.add(closing)
        if (pending.size > MOST_PENDING) pending.removeAt(0)
    }

    fun forget() = pending.clear()

    fun selected(text: String) {
        if (PAIRS.any { it.value in pending && (it.key in text || it.value in text) }) forget()
    }

    fun steps(typed: Iterable<String>, after: String?): Boolean {
        val closing = pending.lastOrNull() ?: return false
        if (closing !in typed || after?.startsWith(closing) != true) return false
        pending.removeAt(pending.lastIndex)
        return true
    }

    fun emptyAround(before: String?, after: String?): Int {
        val closing = pending.lastOrNull() ?: return 0
        val opening = PAIRS.entries.firstOrNull { it.value == closing && before?.endsWith(it.key) == true } ?: return 0
        if (after?.startsWith(closing) != true) return 0
        pending.removeAt(pending.lastIndex)
        return opening.key.length
    }

    fun closingFor(text: String, before: String?): String? {
        val opening = text.takeLast(1)
        val closing = PAIRS[opening] ?: return null
        val preceding = text.dropLast(1).ifEmpty { before.orEmpty() }.lastOrNull()
        if (opening.single() in SAME_KEY_QUOTES && preceding != null && preceding.isAsciiLetter()) return null
        return closing
    }

    fun drawnPair(text: String): Pair<String, String>? {
        if (text.length != 2) return null
        val opening = text.take(1)
        return (opening to text.drop(1)).takeIf { PAIRS[opening] == it.second }
    }

    fun closingsTypedBy(ascii: Char): List<String> =
        KEYED_CLOSINGS[ascii].orEmpty() + ascii.toString() + fullWidthOf(ascii).toString()

    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

    private companion object {
        val PAIRS = mapOf(
            "（" to "）", "【" to "】", "《" to "》", "〈" to "〉", "「" to "」", "『" to "』", "“" to "”", "‘" to "’",
            "〔" to "〕", "｛" to "｝", "［" to "］",
            "(" to ")", "[" to "]", "{" to "}", "\"" to "\"", "'" to "'"
        )
        val KEYED_CLOSINGS = mapOf(
            '"' to listOf("”"),
            '\'' to listOf("’"),
            ')' to listOf("）"),
            ']' to listOf("】", "」"),
            '>' to listOf("》", "〉"),
            '}' to listOf("}", "｝", "』")
        )
    }
}
