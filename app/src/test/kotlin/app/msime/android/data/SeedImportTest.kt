/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeedImportTest {
    @Test
    fun theEngineRepliesAreReadBack() {
        assertEquals(
            listOf(SeedSource("seed-1", false, 3, "rime", "一\t二")),
            seedSourcesFrom("seed-1\t0\t3\trime\t一\t二")
        )
        assertEquals(emptyList<SeedSource>(), seedSourcesFrom(""))
        assertEquals(
            EntryPage.Found(2, listOf(DictionaryEntry("q'ban", "Q版", 10, WordKind.LATIN, readOnly = true))),
            seedPageFrom("2\n5\tq'ban\tQ版\t10", false)
        )
        assertEquals(
            SeedReply(0, 4, 2, 1, listOf(FailedLine(7, EntryError.TOO_LONG, "甲\t乙"))),
            seedReplyFrom("0\t4\t2\t1\n7\t${EntryError.TOO_LONG.ordinal}\t甲\t乙")
        )
    }

    @Test
    fun aSourceNameIsCleanedAndBounded() {
        assertEquals("词库", sourceName(" 词\u0001库 ", "备用"))
        assertEquals("备用", sourceName("  ", "备用"))
        assertEquals("𠀀".repeat(80), sourceName("𠀀".repeat(81), ""))
    }

    @Test
    fun aFileThatCannotBeReadAsTextSaysWhy() {
        fun problem(text: ImportText) = textSeedFile("a") { text }.prepare().first
        assertEquals(FileProblem.EMPTY, problem(ImportText.Empty))
        assertEquals(FileProblem.TOO_LARGE, problem(ImportText.TooLarge))
        assertEquals(FileProblem.BINARY, problem(ImportText.Read("ab\u0000cd")))
        assertNull(problem(ImportText.Read("水杉\n")))
        assertEquals("rime", textSeedFile("a") { ImportText.Read("水杉\tshui shan\n") }.prepare().second?.format)
    }

    @Test
    fun nothingStartsWithoutAFile() {
        val importer = SeedImporter(Executor { it.run() }, Executor { it.run() })
        assertEquals(false, importer.start(emptyList()) { error("no job is wanted") })
        assertEquals(false, importer.running)
    }
}
