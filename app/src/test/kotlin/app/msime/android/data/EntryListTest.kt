/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeEntries(count: Int) : EntrySource {
    val stored = (1..count).map { DictionaryEntry("k$it", "词$it", 10) }.toMutableList()
    val refused = mutableSetOf<String>()
    var searchable = true

    override fun page(query: String, offset: Int, limit: Int): EntryPage {
        if (!searchable) return EntryPage.Rejected(EntryError.INCOMPLETE_PINYIN)
        val matching = stored.filter { it.text.startsWith(query) }
        return EntryPage.Found(matching.size, matching.drop(offset).take(limit))
    }

    override fun remove(entry: DictionaryEntry): EntryError? {
        if (entry.text in refused) return EntryError.WRITE_FAILED
        stored.remove(entry)
        return null
    }
}

class EntryListTest {
    @Test
    fun entriesArriveAHundredAtATimeWithTheTotalCount() {
        val list = EntryList(FakeEntries(250))
        list.search("")
        assertEquals(250, list.total)
        assertEquals(100, list.entries.size)
        assertTrue(list.loadMore())
        assertTrue(list.loadMore())
        assertEquals(250, list.entries.size)
        assertFalse(list.loadMore())
    }

    @Test
    fun aRejectedQueryShowsItsReasonAndNoEntries() {
        val source = FakeEntries(3)
        val list = EntryList(source)
        list.search("")
        source.searchable = false
        list.search("nh")
        assertEquals(EntryError.INCOMPLETE_PINYIN, list.rejection)
        assertEquals(emptyList<DictionaryEntry>(), list.entries)
        assertEquals(0, list.total)
    }

    @Test
    fun selectingAllTakesTheLoadedRowsOnly() {
        val list = EntryList(FakeEntries(150))
        list.search("")
        list.selectAll()
        assertEquals(100, list.selected.size)
        list.toggle(list.entries[0])
        assertEquals(99, list.selected.size)
    }

    @Test
    fun aNewSearchForgetsTheSelection() {
        val list = EntryList(FakeEntries(5))
        list.search("")
        list.selectAll()
        list.search("词1")
        assertEquals(emptySet<DictionaryEntry>(), list.selected)
    }

    @Test
    fun removingKeepsAsManyRowsLoadedAsBefore() {
        val source = FakeEntries(250)
        val list = EntryList(source)
        list.search("")
        list.loadMore()
        list.toggle(list.entries[0])
        list.toggle(list.entries[1])
        assertEquals(Removal(2, 0, null), list.removeSelected())
        assertEquals(248, list.total)
        assertEquals(200, list.entries.size)
        assertEquals("词3", list.entries.first().text)
        assertEquals(emptySet<DictionaryEntry>(), list.selected)
    }

    @Test
    fun aFailedRemovalDoesNotStopTheOthersAndGivesTheFirstReason() {
        val source = FakeEntries(5)
        source.refused += "词2"
        val list = EntryList(source)
        list.search("")
        list.selectAll()
        assertEquals(Removal(4, 1, EntryError.WRITE_FAILED), list.removeSelected())
        assertEquals(listOf("词2"), list.entries.map { it.text })
    }
}
