/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class Queued : Executor {
    val tasks = ArrayDeque<Runnable>()

    override fun execute(command: Runnable) {
        tasks.addLast(command)
    }

    fun drain() {
        while (tasks.isNotEmpty()) tasks.removeFirst().run()
    }
}

class ImportBatchTest {
    private val background = Queued()
    private val main = Queued()

    private fun batch() = ImportBatch(background, main)

    private fun file(name: String, text: ImportText?) = ImportFileSource(name) { checkNotNull(text) { "unreadable" } }

    private fun run() {
        repeat(5) {
            background.drain()
            main.drain()
        }
    }

    private val accept: (String) -> FileImport = { FileImport(true, it.length, 0, emptyList()) }

    @Test
    fun eachFileIsImportedInTurnAndAnUnreadableOneDoesNotStopTheRest() {
        val batch = batch()
        batch.start(
            listOf(file("a", ImportText.Read("ab")), file("b", null), file("c", ImportText.Read("abc"))),
            apply = accept
        )
        run()
        val report = checkNotNull(batch.report)
        assertEquals(5, report.imported)
        assertEquals(listOf("b" to FileProblem.UNREADABLE), report.fileProblems)
    }

    @Test
    fun emptyOversizedAndUnwritableFilesAreReportedAsAWhole() {
        val batch = batch()
        batch.start(
            listOf(file("e", ImportText.Empty), file("l", ImportText.TooLarge), file("w", ImportText.Read("x")))
        ) {
            FileImport(false, 0, 0, emptyList())
        }
        run()
        assertEquals(
            listOf("e" to FileProblem.EMPTY, "l" to FileProblem.TOO_LARGE, "w" to FileProblem.WRITE_FAILED),
            checkNotNull(batch.report).fileProblems
        )
    }

    @Test
    fun aFileWithNothingToImportIsAProblemOfItsOwn() {
        val batch = batch()
        batch.start(listOf(file("n", ImportText.Read("# only a comment")))) { FileImport(true, 0, 0, emptyList()) }
        run()
        assertEquals(listOf("n" to FileProblem.NO_ENTRIES), checkNotNull(batch.report).fileProblems)
    }

    @Test
    fun failedLinesKeepTheNameOfTheirFile() {
        val batch = batch()
        batch.start(listOf(file("a", ImportText.Read("x")))) {
            FileImport(true, 0, 0, listOf(FailedLine(3, EntryError.FORMAT, "x")))
        }
        run()
        assertEquals(listOf("a" to FailedLine(3, EntryError.FORMAT, "x")), checkNotNull(batch.report).failures)
    }

    @Test
    fun aSecondBatchCannotStartWhileOneIsRunning() {
        val batch = batch()
        assertTrue(batch.start(listOf(file("a", ImportText.Read("x"))), apply = accept))
        assertFalse(batch.start(listOf(file("b", ImportText.Read("x"))), apply = accept))
        run()
        assertTrue(batch.start(listOf(file("b", ImportText.Read("x"))), apply = accept))
    }

    @Test
    fun aListenerAttachedLaterStillSeesTheResult() {
        val batch = batch()
        batch.start(listOf(file("a", ImportText.Read("x"))), apply = accept)
        run()
        var seen: ImportReport? = null
        batch.observe { seen = batch.report }
        assertEquals(1, seen?.imported)
    }
}
