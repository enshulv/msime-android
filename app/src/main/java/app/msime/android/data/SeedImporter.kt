/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.os.Handler
import android.os.Looper
import app.msime.android.engine.SeedImportJob
import app.msime.android.engine.SeedStatus
import java.util.concurrent.Executor

private const val PROGRESS_FULL = 1000

data class SeedReply(
    val status: Int,
    val imported: Int,
    val skipped: Int,
    val failed: Int,
    val lines: List<FailedLine>
) {
    val ready: Boolean get() = status == SeedStatus.READY.code
    val nothingNew: Boolean get() = status == SeedStatus.NOTHING.code
}

fun seedReplyFrom(reply: String): SeedReply {
    val lines = reply.split('\n')
    val (status, imported, skipped, failed) = lines.first().split('\t')
    val failures = lines.drop(1).map { line ->
        val (number, error, raw) = line.split('\t', limit = 3)
        FailedLine(number.toInt(), entryError(error), raw)
    }
    return SeedReply(status.toInt(), imported.toInt(), skipped.toInt(), failed.toInt(), failures)
}

class SeedContent(val format: String, val read: (SeedImportJob) -> String)

class SeedFile(val name: String, val prepare: () -> Pair<FileProblem?, SeedContent?>)

fun textSeedFile(name: String, text: () -> ImportText): SeedFile = SeedFile(name, {
    when (val read = text()) {
        ImportText.Empty -> FileProblem.EMPTY to null

        ImportText.TooLarge -> FileProblem.TOO_LARGE to null

        is ImportText.Read -> if ('\u0000' in read.text) {
            FileProblem.BINARY to null
        } else {
            val format = if ('\t' in read.text) "rime" else "libime"
            null to SeedContent(format) { it.readText(read.text) }
        }
    }
})

data class SeedReport(
    val files: Int = 0,
    val imported: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val cancelled: Boolean = false,
    val failures: List<Pair<String, FailedLine>> = emptyList(),
    val problems: List<Pair<String, FileProblem>> = emptyList()
)

class SeedImporter(private val background: Executor, private val main: Executor) {
    var running = false
        private set
    var done = 0
        private set
    var files = 0
        private set
    var report: SeedReport? = null
        private set
    private var job: SeedImportJob? = null
    private var stopping = false
    private var listener: (() -> Unit)? = null

    val percent: Int get() = (job?.progress ?: 0) * 100 / PROGRESS_FULL

    fun observe(changed: () -> Unit) {
        listener = changed
        changed()
    }

    fun release(observed: () -> Unit) {
        if (listener === observed) listener = null
    }

    fun dismiss() {
        report = null
    }

    fun cancel() {
        if (!running) return
        stopping = true
        job?.cancel()
    }

    fun start(sources: List<SeedFile>, begin: () -> SeedImportJob): Boolean {
        if (running || sources.isEmpty()) return false
        running = true
        stopping = false
        done = 0
        files = sources.size
        report = null
        val jobs = sources.map { it to begin() }
        step(jobs, SeedReport(files = sources.size))
        listener?.invoke()
        return true
    }

    private fun step(jobs: List<Pair<SeedFile, SeedImportJob>>, total: SeedReport) {
        if (done >= jobs.size || stopping) {
            jobs.drop(done).forEach { it.second.close() }
            job = null
            running = false
            report = total.copy(cancelled = stopping)
            listener?.invoke()
            return
        }
        val (file, current) = jobs[done]
        job = current
        background.execute {
            val outcome = runCatching {
                val (problem, content) = file.prepare()
                if (content == null) problem to null else null to (content.format to content.read(current))
            }.getOrElse { FileProblem.UNREADABLE to null }
            main.execute {
                val next = add(total, file, current, outcome)
                current.close()
                done++
                listener?.invoke()
                step(jobs, next)
            }
        }
    }

    private fun add(
        total: SeedReport,
        file: SeedFile,
        current: SeedImportJob,
        outcome: Pair<FileProblem?, Pair<String, String>?>
    ): SeedReport {
        fun refused(problem: FileProblem) = total.copy(problems = total.problems + (file.name to problem))
        val (problem, read) = outcome
        if (read == null) return refused(problem ?: FileProblem.UNREADABLE)
        val reply = seedReplyFrom(read.second)
        if (reply.status == SeedStatus.CANCELLED.code || stopping) return total
        if (reply.status == SeedStatus.UNREADABLE.code) return refused(FileProblem.UNREADABLE)
        if (reply.status == SeedStatus.TOO_MANY.code) return refused(FileProblem.TOO_MANY)
        val stored =
            reply.nothingNew ||
                (
                    reply.ready &&
                        current.commit(sourceName(file.name.substringBeforeLast('.'), file.name), read.first)
                    )
        if (!stored) return refused(FileProblem.WRITE_FAILED)
        val counted = total.copy(
            imported = total.imported + reply.imported,
            skipped = total.skipped + reply.skipped,
            failed = total.failed + reply.failed,
            failures = total.failures + reply.lines.map { file.name to it }
        )
        if (reply.imported + reply.skipped + reply.failed > 0) return counted
        return counted.copy(problems = counted.problems + (file.name to FileProblem.NO_ENTRIES))
    }
}

val seedImport: SeedImporter by lazy {
    val handler = Handler(Looper.getMainLooper())
    SeedImporter(dataExecutor) { handler.post(it) }
}
