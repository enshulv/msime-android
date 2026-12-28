/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

const val ENTRY_PAGE_SIZE = 100

enum class EntryError {
    NONE,
    FORMAT,
    EMPTY_FIELD,
    WEIGHT_NOT_NUMBER,
    WEIGHT_TOO_LARGE,
    INCOMPLETE_PINYIN,
    SYLLABLE_COUNT,
    WUBI_CODE,
    ENGLISH,
    PHRASE,
    PHRASE_TOO_LONG,
    EXISTS,
    CHANGED_EXISTS,
    MISSING,
    READ_ONLY,
    WRITE_FAILED,
    NOT_HAN_ONLY,
    UNKNOWN_HAN,
    WUBI_CODE_MISSING,
    JAPANESE_READING,
    TOO_LONG,
    LETTERS_WORD,
    LETTERS_READING,
    LETTERS_AMBIGUOUS
}

enum class WordKind { PINYIN, WUBI86, WUBI98, WUBI_NEW_CENTURY, ENGLISH, LATIN, JAPANESE, ZHUYIN, PHRASE }

data class DictionaryEntry(
    val key: String,
    val text: String,
    val weight: Long,
    val kind: WordKind = WordKind.PINYIN,
    val readOnly: Boolean = false
)

sealed interface EntryPage {
    data class Found(val total: Int, val entries: List<DictionaryEntry>) : EntryPage

    data class Rejected(val reason: EntryError) : EntryPage
}

interface EntrySource {
    fun page(query: String, offset: Int, limit: Int): EntryPage

    fun remove(entry: DictionaryEntry): EntryError?
}

data class Removal(val removed: Int, val failed: Int, val firstReason: EntryError?)

class EntryList(private val source: EntrySource) {
    private var query = ""
    private val loaded = mutableListOf<DictionaryEntry>()
    private val picked = linkedSetOf<DictionaryEntry>()

    val entries: List<DictionaryEntry>
        get() = loaded
    val selected: Set<DictionaryEntry>
        get() = picked
    var total = 0
        private set
    var rejection: EntryError? = null
        private set

    fun search(text: String) {
        query = text
        picked.clear()
        reload(ENTRY_PAGE_SIZE)
    }

    fun refresh() {
        reload(maxOf(loaded.size, ENTRY_PAGE_SIZE))
        picked.retainAll(loaded.toSet())
    }

    fun loadMore(): Boolean {
        if (loaded.size >= total) return false
        val page = source.page(query, loaded.size, ENTRY_PAGE_SIZE) as? EntryPage.Found ?: return false
        total = page.total
        loaded += page.entries
        return page.entries.isNotEmpty()
    }

    fun toggle(entry: DictionaryEntry) {
        if (!picked.remove(entry) && !entry.readOnly) picked.add(entry)
    }

    fun selectAll() {
        picked += loaded.filterNot { it.readOnly }
    }

    fun clearSelection() = picked.clear()

    fun removeSelected(): Removal {
        val reasons = picked.map { source.remove(it) }
        picked.clear()
        refresh()
        return Removal(reasons.count { it == null }, reasons.count { it != null }, reasons.firstOrNull { it != null })
    }

    private fun reload(wanted: Int) {
        val page = source.page(query, 0, wanted)
        loaded.clear()
        rejection = (page as? EntryPage.Rejected)?.reason
        val found = page as? EntryPage.Found
        total = found?.total ?: 0
        loaded += found?.entries.orEmpty()
    }
}
