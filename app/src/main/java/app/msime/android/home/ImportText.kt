/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.res.Resources
import app.msime.android.R
import app.msime.android.data.custom.ImportDetail
import app.msime.android.data.custom.ImportProblem
import app.msime.android.data.custom.LayoutErrorCode

private const val LISTED_LINES = 8

fun Resources.describe(detail: ImportDetail): String = when (detail) {
    is ImportDetail.TableStored ->
        getString(R.string.custom_table_stored, detail.characters, detail.skippedLines)

    is ImportDetail.TranslationsStored -> {
        val entries = detail.summary.entries
        val bad = detail.summary.badLines
        if (bad.isEmpty()) {
            getString(R.string.custom_translations_stored, entries)
        } else {
            getString(R.string.custom_translations_stored_partly, entries, bad.size, listed(bad))
        }
    }
}

fun Resources.describe(problem: ImportProblem): String = when (problem) {
    ImportProblem.WriteFailed -> getString(R.string.custom_write_failed)
    ImportProblem.LayoutTooLarge -> getString(R.string.custom_layout_too_large)
    ImportProblem.LayoutUnreadable -> getString(R.string.custom_unreadable)
    is ImportProblem.NoTableLine -> nothingUsable(problem.badLines, R.string.custom_no_table_line)
    is ImportProblem.NoTranslationLine -> nothingUsable(problem.badLines, R.string.custom_no_translation_line)
    is ImportProblem.Layout -> layoutError(problem.code, problem.args)
}

fun Resources.describe(problems: List<ImportProblem>): String = problems.joinToString("\n") { describe(it) }

private fun Resources.layoutError(code: LayoutErrorCode, args: List<String>): String {
    val text = when (code) {
        LayoutErrorCode.FILE_TOO_LARGE -> R.string.layout_error_file_too_large
        LayoutErrorCode.SYNTAX -> R.string.layout_error_syntax
        LayoutErrorCode.ZERO_INITIAL_CLASH -> R.string.layout_error_zero_initial_clash
        LayoutErrorCode.SYLLABLE_UNREADABLE -> R.string.layout_error_syllable_unreadable
        LayoutErrorCode.SYLLABLE_MISREAD -> R.string.layout_error_syllable_misread
        LayoutErrorCode.MORE_SYLLABLES_WRONG -> R.string.layout_error_more_syllables_wrong
        LayoutErrorCode.UNKNOWN_TABLE -> R.string.layout_error_unknown_table
        LayoutErrorCode.UNKNOWN_FIELD -> R.string.layout_error_unknown_field
        LayoutErrorCode.UNKNOWN_INITIAL -> R.string.layout_error_unknown_initial
        LayoutErrorCode.UNKNOWN_FINAL -> R.string.layout_error_unknown_final
        LayoutErrorCode.UNKNOWN_ZERO_INITIAL -> R.string.layout_error_unknown_zero_initial
        LayoutErrorCode.INITIAL_MISSING -> R.string.layout_error_initial_missing
        LayoutErrorCode.INITIAL_NOT_A_LETTER -> R.string.layout_error_initial_not_a_letter
        LayoutErrorCode.INITIAL_CLASH -> R.string.layout_error_initial_clash
        LayoutErrorCode.FINALS_MISSING -> R.string.layout_error_finals_missing
        LayoutErrorCode.FINAL_BAD_KEY -> R.string.layout_error_final_bad_key
        LayoutErrorCode.ZERO_RULE_MISSING -> R.string.layout_error_zero_rule_missing
        LayoutErrorCode.ZERO_RULE_BAD -> R.string.layout_error_zero_rule_bad
        LayoutErrorCode.ZERO_CODE_LENGTH -> R.string.layout_error_zero_code_length
    }
    if (code != LayoutErrorCode.FINALS_MISSING) return getString(text, *args.toTypedArray())
    return getString(text, args.joinToString(getString(R.string.list_separator)))
}

private fun Resources.nothingUsable(bad: List<Int>, explained: Int): String =
    if (bad.isEmpty()) getString(R.string.custom_no_usable_line) else getString(explained, listed(bad))

private fun Resources.listed(lines: List<Int>): String {
    val numbers = lines.take(LISTED_LINES).joinToString(getString(R.string.list_separator))
    val form = if (lines.size > LISTED_LINES) R.string.custom_lines_and_more else R.string.custom_lines
    return getString(form, numbers)
}
