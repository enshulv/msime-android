/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

private const val CODE_LENGTH = 2

class HelpcodeRows(val characters: Int, val skipped: List<Int>)

fun helpcodeLines(bytes: ByteArray): List<String> =
    String(bytes, Charsets.UTF_8).removePrefix("\uFEFF").split('\n').map { it.removeSuffix("\r") }

fun readHelpcodeRows(bytes: ByteArray): HelpcodeRows {
    val characters = HashSet<String>()
    val skipped = ArrayList<Int>()
    helpcodeLines(bytes).forEachIndexed { index, line ->
        if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
        val character = line.substringBefore('=', "")
        val code = line.substringAfter('=', "").take(CODE_LENGTH)
        val single = character.isNotEmpty() && character.codePointCount(0, character.length) == 1 &&
            '\uFFFD' !in character
        if (single && code.isNotEmpty() && code.all { it in 'a'..'z' }) {
            characters.add(character)
        } else {
            skipped.add(index + 1)
        }
    }
    return HelpcodeRows(characters.size, skipped)
}
