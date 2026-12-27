/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.res.Resources
import app.msime.android.R

private const val LONGEST_WHOLE_PREVIEW = 199
private const val CUT_PREVIEW = 32
private const val MORE_LINES = "↵"

data class ImportCounts(val imported: Int, val skipped: Int, val failed: Int)

fun phrasePreview(text: String): String {
    if (text.codePointCount(0, text.length) > LONGEST_WHOLE_PREVIEW) {
        return text.substring(0, text.offsetByCodePoints(0, CUT_PREVIEW)).substringBefore('\n')
    }
    val first = text.substringBefore('\n')
    return if (first.length == text.length) first else first + MORE_LINES
}

fun importSummary(resources: Resources, counts: ImportCounts, files: Int, failedFiles: Int): String {
    val summary = resources.getString(
        R.string.dictionary_import_summary,
        counts.imported,
        counts.skipped,
        counts.failed
    )
    if (files <= 1 || failedFiles == 0) return summary
    return resources.getString(R.string.dictionary_import_failed_files, summary, failedFiles)
}
