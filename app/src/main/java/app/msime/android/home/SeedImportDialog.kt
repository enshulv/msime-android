/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.data.SeedImporter
import app.msime.android.data.SeedReport
import app.msime.android.data.WordKind
import com.google.android.material.dialog.MaterialAlertDialogBuilder

private const val PROGRESS_MILLIS = 200L

fun seedReportText(context: Context, report: SeedReport): String {
    val messages = DictionaryMessages(context)
    val counts = ImportCounts(report.imported, report.skipped, report.failed)
    val lines = mutableListOf(importSummary(context.resources, counts, report.files, report.problems.size))
    if (report.cancelled) lines.add(0, context.getString(R.string.seed_cancelled))
    report.problems.forEach { (file, problem) ->
        lines += context.getString(R.string.dictionary_file_problem, file, messages.problem(problem))
    }
    report.failures.forEach { (file, line) ->
        lines += context.getString(
            R.string.dictionary_failed_line,
            file,
            line.line,
            line.raw,
            messages.error(line.error, WordKind.PINYIN)
        )
    }
    val unlisted = report.failed - report.failures.size
    if (unlisted > 0) lines += context.getString(R.string.seed_more_failures, unlisted)
    return lines.joinToString("\n")
}

class SeedImportDialog(
    private val context: Context,
    private val importer: SeedImporter,
    private val shown: (String) -> CharSequence,
    private val finished: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private var progress: AlertDialog? = null
    private val tick = Runnable { changed() }
    private val observer: () -> Unit = { changed() }

    fun start() = importer.observe(observer)

    fun stop() {
        importer.release(observer)
        handler.removeCallbacks(tick)
        progress?.dismiss()
        progress = null
    }

    private fun changed() {
        handler.removeCallbacks(tick)
        if (importer.running) {
            val message = shown(
                context.getString(
                    R.string.seed_importing,
                    minOf(importer.done + 1, importer.files),
                    importer.files,
                    importer.percent
                )
            )
            val dialog = progress ?: MaterialAlertDialogBuilder(context)
                .setCancelable(false)
                .setMessage(message)
                .setNegativeButton(R.string.cancel) { _, _ -> importer.cancel() }
                .show()
                .also { progress = it }
            dialog.setMessage(message)
            handler.postDelayed(tick, PROGRESS_MILLIS)
            return
        }
        progress?.dismiss()
        progress = null
        val report = importer.report ?: return
        importer.dismiss()
        finished()
        val text = shown(seedReportText(context, report))
        MaterialAlertDialogBuilder(context)
            .setTitle(R.string.dictionary_import_result)
            .setMessage(text)
            .setPositiveButton(R.string.close, null)
            .setNeutralButton(R.string.dictionary_copy) { _, _ ->
                context.getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("msime-dictionary", text))
            }
            .show()
    }
}
