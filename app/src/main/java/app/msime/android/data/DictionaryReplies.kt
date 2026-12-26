/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

data class SaveResult(val error: EntryError, val characters: Int, val syllables: Int)

data class FailedLine(val line: Int, val error: EntryError, val raw: String)

data class FileImport(val written: Boolean, val imported: Int, val skipped: Int, val failures: List<FailedLine>)

fun pageFrom(reply: String): EntryPage {
    val lines = reply.split('\n')
    val (rejection, total) = lines.first().split('\t')
    val reason = entryError(rejection)
    if (reason != EntryError.NONE) return EntryPage.Rejected(reason)
    val rows = lines.drop(1).map { line ->
        val (kind, key, text, weight) = line.split('\t')
        DictionaryEntry(key, text, weight.toLong(), WordKind.entries[kind.toInt()])
    }
    return EntryPage.Found(total.toInt(), rows)
}

private val escape = Regex("""\\([nt\\])""")

private fun unescaped(text: String): String = escape.replace(text) {
    when (it.groupValues[1]) {
        "n" -> "\n"
        "t" -> "\t"
        else -> "\\"
    }
}

fun phrasePageFrom(reply: String): EntryPage {
    val lines = reply.split('\n')
    val (rejection, total) = lines.first().split('\t')
    val reason = entryError(rejection)
    if (reason != EntryError.NONE) return EntryPage.Rejected(reason)
    val rows = lines.drop(1).map { line ->
        val (code, body, weight) = line.split('\t')
        DictionaryEntry(code, unescaped(body), weight.toLong(), WordKind.PHRASE)
    }
    return EntryPage.Found(total.toInt(), rows)
}

fun saveResultFrom(reply: String): SaveResult {
    val (error, characters, syllables) = reply.split('\t')
    return SaveResult(entryError(error), characters.toInt(), syllables.toInt())
}

fun fileImportFrom(reply: String): FileImport {
    val lines = reply.split('\n')
    val (written, imported, skipped) = lines.first().split('\t')
    val failures = lines.drop(1).map { line ->
        val (number, error, raw) = line.split('\t', limit = 3)
        FailedLine(number.toInt(), entryError(error), raw)
    }
    return FileImport(written == "1", imported.toInt(), skipped.toInt(), failures)
}

fun entryError(code: String): EntryError = EntryError.entries[code.toInt()]
