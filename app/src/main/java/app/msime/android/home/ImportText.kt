/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.res.Resources
import app.msime.android.R
import app.msime.android.data.TableProblem
import app.msime.android.data.custom.ImportDetail
import app.msime.android.data.custom.ImportProblem
import app.msime.android.data.custom.LayoutErrorCode

private const val LISTED_LINES = 8

fun Resources.describe(detail: ImportDetail): String = when (detail) {
    is ImportDetail.CodeTableStored -> codeTableStored(detail)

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
    is ImportProblem.CodeTable -> getString(codeTableProblem(problem.problem))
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

private fun Resources.codeTableStored(detail: ImportDetail.CodeTableStored): String {
    val name = getString(WUBI_TABLE_NAMES[detail.version])
    val skipped = if (detail.skippedLines == 0) {
        null
    } else {
        val count = getString(R.string.wubi_table_stored_skipped, detail.skippedLines)
        if (detail.badLines.isEmpty()) count else count + "\n" + listed(detail.badLines)
    }
    return listOfNotNull(
        getString(R.string.wubi_table_stored, name, detail.entries),
        skipped,
        getString(R.string.wubi_table_stored_choose).takeUnless { detail.inUse }
    ).joinToString("\n")
}

private fun codeTableProblem(problem: TableProblem): Int = when (problem) {
    TableProblem.NOT_UTF8 -> R.string.wubi_table_not_utf8
    TableProblem.TOO_LARGE -> R.string.wubi_table_too_large
    TableProblem.NO_ENTRIES -> R.string.wubi_table_empty
    TableProblem.NOT_A_CODE_TABLE -> R.string.wubi_table_not_a_table
    TableProblem.UNREADABLE -> R.string.custom_unreadable
    TableProblem.WRITE_FAILED, TableProblem.NONE -> R.string.custom_write_failed
}

private fun Resources.nothingUsable(bad: List<Int>, explained: Int): String =
    if (bad.isEmpty()) getString(R.string.custom_no_usable_line) else getString(explained, listed(bad))

private fun Resources.listed(lines: List<Int>): String {
    val numbers = lines.take(LISTED_LINES).joinToString(getString(R.string.list_separator))
    val form = if (lines.size > LISTED_LINES) R.string.custom_lines_and_more else R.string.custom_lines
    return getString(form, numbers)
}
