/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.browsePhrases
import app.msime.android.engine.browseWords
import app.msime.android.engine.deletePhrase
import app.msime.android.engine.deleteWord
import app.msime.android.engine.exportPhrases
import app.msime.android.engine.exportWords
import app.msime.android.engine.importPhrases
import app.msime.android.engine.importWords
import app.msime.android.engine.savePhrase
import app.msime.android.engine.saveWord

private const val NO_WEIGHT = -1L

class DictionaryRepository(private val engine: MsimeEngine) {
    fun entries(kind: WordKind): EntrySource = object : EntrySource {
        override fun page(query: String, offset: Int, limit: Int): EntryPage = if (kind == WordKind.PHRASE) {
            phrasePageFrom(engine.browsePhrases(query, false, offset, limit))
        } else {
            pageFrom(engine.browseWords(kind.ordinal, query, offset, limit))
        }

        override fun remove(entry: DictionaryEntry): EntryError? {
            val code = if (entry.kind == WordKind.PHRASE) {
                engine.deletePhrase(entry.key, entry.text)
            } else {
                engine.deleteWord(entry.kind.ordinal, entry.key, entry.text)
            }
            return EntryError.entries[code].takeIf { it != EntryError.NONE }
        }
    }

    fun save(kind: WordKind, old: DictionaryEntry?, word: String, typed: String, weight: Long?): SaveResult {
        val chosen = weight ?: NO_WEIGHT
        if (kind == WordKind.PHRASE) {
            val error = engine.savePhrase(old?.key, old?.text, typed, word, chosen)
            return SaveResult(EntryError.entries[error], 0, 0)
        }
        val target = old?.kind?.ordinal ?: kind.ordinal
        return saveResultFrom(engine.saveWord(target, old?.key, old?.text, word, typed, chosen))
    }

    fun export(kind: WordKind): String =
        if (kind == WordKind.PHRASE) engine.exportPhrases() else engine.exportWords(kind.ordinal)

    fun import(kind: WordKind, content: String, annotate: Boolean): FileImport = fileImportFrom(
        if (kind == WordKind.PHRASE) {
            engine.importPhrases(content)
        } else {
            engine.importWords(kind.ordinal, content, annotate)
        }
    )
}
