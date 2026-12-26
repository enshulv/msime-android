/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

class TranslationLines(val words: Map<String, String>, val badLines: List<Int>)

private const val NEWLINE = '\n'.code.toByte()

fun parseTranslations(bytes: ByteArray): TranslationLines {
    val words = HashMap<String, String>()
    val bad = ArrayList<Int>()
    val decoder = Charsets.UTF_8.newDecoder()
    var start = 0
    var number = 0
    while (start < bytes.size) {
        var end = start
        while (end < bytes.size && bytes[end] != NEWLINE) end++
        number++
        val decoded = try {
            decoder.decode(ByteBuffer.wrap(bytes, start, end - start)).toString().removeSuffix("\r")
        } catch (e: CharacterCodingException) {
            null
        }
        start = end + 1
        val line = if (number == 1) decoded?.removePrefix("\uFEFF") else decoded
        if (line != null && (line.isEmpty() || line.startsWith("#"))) continue
        val source = line?.substringBefore('\t', "")?.trim()
        val translation = line?.substringAfter('\t', "")?.trim()
        if (source.isNullOrEmpty() || translation.isNullOrEmpty()) bad.add(number) else words[source] = translation
    }
    return TranslationLines(words, bad)
}
