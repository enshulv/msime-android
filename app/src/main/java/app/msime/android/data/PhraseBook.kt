/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.content.Context
import app.msime.android.core.MsimeEngine
import app.msime.android.privacy.RecordPermit

const val COMMON_PHRASE_CODE = "cyy"

private const val PAGE = 200
private const val SHARED_PHRASE_WEIGHT = -1_000_000

data class Tally(val added: Int, val present: Int, val refused: Int)

enum class Kept { ADDED, ALREADY, REFUSED }

class PhraseBook(private val engine: MsimeEngine) : AutoCloseable {
    private val phrases = DictionaryRepository(engine)

    fun texts(code: String): Set<String> = list(code).toHashSet()

    fun list(code: String): List<String> {
        val source = phrases.entries(WordKind.PHRASE)
        val texts = ArrayList<String>()
        var offset = 0
        do {
            val page = source.page(code, offset, PAGE) as? EntryPage.Found ?: break
            page.entries.filter { it.key == code }.mapTo(texts) { it.text }
            offset += page.entries.size
        } while (page.entries.isNotEmpty() && offset < page.total)
        return texts
    }

    fun add(code: String, texts: List<String>): Tally? {
        val lines = texts.joinToString("") { "$code\t${onOneLine(it)}\t$SHARED_PHRASE_WEIGHT\n" }
        val written = phrases.import(WordKind.PHRASE, lines, false)
        return if (written.written) Tally(written.imported, written.skipped, written.failures.size) else null
    }

    fun keep(permit: RecordPermit, text: String): Kept {
        if (!permit.current) return Kept.REFUSED
        if (text in texts(COMMON_PHRASE_CODE)) return Kept.ALREADY
        val error = phrases.save(WordKind.PHRASE, null, text, COMMON_PHRASE_CODE, null).error
        return if (error == EntryError.NONE) Kept.ADDED else Kept.REFUSED
    }

    fun remove(code: String, text: String) {
        phrases.entries(WordKind.PHRASE).remove(DictionaryEntry(code, text, 0, WordKind.PHRASE))
    }

    private fun onOneLine(text: String): String = text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")

    override fun close() = engine.close()
}

fun openPhraseBook(context: Context): PhraseBook {
    val engine = MsimeEngine()
    BundledDictionaries.open(engine, context)
    return PhraseBook(engine)
}
