/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.content.Context
import app.msime.android.core.MsimeEngine

const val COMMON_PHRASE_CODE = "cyy"

private const val PAGE = 200
private const val SHARED_PHRASE_WEIGHT = -1_000_000

data class Tally(val added: Int, val present: Int, val refused: Int)

class PhraseBook(private val engine: MsimeEngine) : AutoCloseable {
    private val phrases = DictionaryRepository(engine)

    fun texts(code: String): Set<String> {
        val source = phrases.entries(WordKind.PHRASE)
        val texts = HashSet<String>()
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

    private fun onOneLine(text: String): String = text.replace("\\", "\\\\").replace("\n", "\\n").replace("\t", "\\t")

    override fun close() = engine.close()
}

fun openPhraseBook(context: Context): PhraseBook {
    val engine = MsimeEngine()
    BundledDictionaries.open(engine, context)
    return PhraseBook(engine)
}
