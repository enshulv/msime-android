/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class DictionaryRepliesTest {
    @Test
    fun aPageCarriesTheTotalAndEachRowItsDictionary() {
        assertEquals(
            EntryPage.Found(
                7,
                listOf(
                    DictionaryEntry("ni'hao", "你好", 900, WordKind.PINYIN),
                    DictionaryEntry("ㄋㄧˇ", "你", 3, WordKind.ZHUYIN)
                )
            ),
            pageFrom("0\t7\n0\tni'hao\t你好\t900\n7\tㄋㄧˇ\t你\t3")
        )
    }

    @Test
    fun aRefusedQueryCarriesItsReason() {
        assertEquals(EntryPage.Rejected(EntryError.INCOMPLETE_PINYIN), pageFrom("5\t0"))
    }

    @Test
    fun aPhrasePageUnescapesTheBodies() {
        assertEquals(
            EntryPage.Found(1, listOf(DictionaryEntry("dz", "a\tb\nc\\n", 10, WordKind.PHRASE))),
            phrasePageFrom("0\t1\ndz\ta\\tb\\nc\\\\n\t10")
        )
    }

    @Test
    fun aRefusedSaveCarriesTheCountsForTheMessage() {
        assertEquals(SaveResult(EntryError.SYLLABLE_COUNT, 3, 2), saveResultFrom("6\t3\t2"))
    }

    @Test
    fun anImportListsEveryFailedLineWithItsTextIncludingTabs() {
        assertEquals(
            FileImport(
                written = true,
                imported = 2,
                skipped = 1,
                failures = listOf(FailedLine(4, EntryError.FORMAT, "泥嚎"), FailedLine(5, EntryError.EMPTY_FIELD, "\ta"))
            ),
            fileImportFrom("1\t2\t1\n4\t1\t泥嚎\n5\t2\t\ta")
        )
    }
}
