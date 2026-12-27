/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor

enum class FileProblem { EMPTY, NO_ENTRIES, UNREADABLE, TOO_LARGE, WRITE_FAILED, BINARY, TOO_MANY }

class ImportFileSource(val name: String, val read: () -> ImportText)

data class ImportReport(
    val files: Int,
    val imported: Int,
    val skipped: Int,
    val failures: List<Pair<String, FailedLine>>,
    val fileProblems: List<Pair<String, FileProblem>>
)

class ImportBatch(private val background: Executor, private val main: Executor) {
    var running = false
        private set
    var done = 0
        private set
    var files = 0
        private set
    var report: ImportReport? = null
        private set
    private var listener: (() -> Unit)? = null
    private var finished: () -> Unit = {}

    fun observe(changed: (() -> Unit)?) {
        listener = changed
        changed?.invoke()
    }

    fun dismiss() {
        report = null
    }

    fun start(sources: List<ImportFileSource>, onFinished: () -> Unit = {}, apply: (String) -> FileImport): Boolean {
        if (running) return false
        finished = onFinished
        running = true
        done = 0
        files = sources.size
        report = null
        step(sources, apply, ImportReport(sources.size, 0, 0, emptyList(), emptyList()))
        listener?.invoke()
        return true
    }

    private fun step(sources: List<ImportFileSource>, apply: (String) -> FileImport, total: ImportReport) {
        val source = sources.getOrNull(done)
        if (source == null) {
            running = false
            report = total
            listener?.invoke()
            finished()
            finished = {}
            return
        }
        background.execute {
            val text = runCatching { source.read() }.getOrNull()
            main.execute {
                val next = add(total, source.name, text, apply)
                done++
                listener?.invoke()
                step(sources, apply, next)
            }
        }
    }

    private fun add(total: ImportReport, name: String, text: ImportText?, apply: (String) -> FileImport): ImportReport {
        fun refused(problem: FileProblem) = total.copy(fileProblems = total.fileProblems + (name to problem))
        return when (text) {
            null -> refused(FileProblem.UNREADABLE)

            ImportText.Empty -> refused(FileProblem.EMPTY)

            ImportText.TooLarge -> refused(FileProblem.TOO_LARGE)

            is ImportText.Read -> {
                val file = apply(text.text)
                if (!file.written) return refused(FileProblem.WRITE_FAILED)
                if (file.imported + file.skipped + file.failures.size == 0) return refused(FileProblem.NO_ENTRIES)
                total.copy(
                    imported = total.imported + file.imported,
                    skipped = total.skipped + file.skipped,
                    failures = total.failures + file.failures.map { name to it }
                )
            }
        }
    }
}

val dictionaryImport: ImportBatch by lazy {
    val handler = Handler(Looper.getMainLooper())
    ImportBatch(dataExecutor) { handler.post(it) }
}
