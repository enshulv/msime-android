/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import java.io.File
import java.io.IOException

class CustomTranslations(private val file: File) {
    data class Summary(val entries: Int, val badLines: Int)

    private class Content(val words: Map<String, String>, val badLines: Int)

    private var stamp: Pair<Long, Long>? = null
    private var content = Content(emptyMap(), 0)

    @Synchronized
    fun lookup(word: String): String? = current().words[word]

    @Synchronized
    fun summary(): Summary = current().let { Summary(it.words.size, it.badLines) }

    private fun current(): Content {
        val latest = file.lastModified() to file.length()
        if (latest != stamp) {
            content = read()
            stamp = latest
        }
        return content
    }

    private fun read(): Content = try {
        val parsed = parseTranslations(if (file.exists()) file.readBytes() else ByteArray(0))
        Content(parsed.words, parsed.badLines.size)
    } catch (e: IOException) {
        Content(emptyMap(), 0)
    }

    companion object {
        const val FILE_NAME = "custom_translations.txt"
    }
}
