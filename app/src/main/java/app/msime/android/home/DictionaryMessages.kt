/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import android.content.res.Resources
import app.msime.android.R
import app.msime.android.data.EntryError
import app.msime.android.data.FileProblem
import app.msime.android.data.ImportReport
import app.msime.android.data.Removal
import app.msime.android.data.WordKind

class DictionaryMessages(private val context: Context) {
    fun error(error: EntryError, kind: WordKind, characters: Int = 0, syllables: Int = 0): String {
        if (error == EntryError.SYLLABLE_COUNT && syllables > 0) {
            return context.getString(R.string.dictionary_error_syllables_counted, characters, syllables)
        }
        if (error == EntryError.FORMAT) return context.getString(R.string.dictionary_error_format, format(kind))
        return context.getString(
            when (error) {
                EntryError.EMPTY_FIELD -> R.string.dictionary_error_empty
                EntryError.WEIGHT_NOT_NUMBER -> R.string.dictionary_error_weight
                EntryError.WEIGHT_TOO_LARGE -> R.string.dictionary_error_weight_large
                EntryError.INCOMPLETE_PINYIN -> R.string.dictionary_error_pinyin
                EntryError.SYLLABLE_COUNT -> R.string.dictionary_error_syllables
                EntryError.WUBI_CODE -> R.string.dictionary_error_wubi
                EntryError.ENGLISH -> R.string.dictionary_error_english
                EntryError.PHRASE -> R.string.dictionary_error_phrase
                EntryError.PHRASE_TOO_LONG -> R.string.dictionary_error_phrase_long
                EntryError.EXISTS -> R.string.dictionary_error_exists
                EntryError.CHANGED_EXISTS -> R.string.dictionary_error_changed_exists
                EntryError.MISSING -> R.string.dictionary_error_missing
                EntryError.READ_ONLY -> R.string.dictionary_error_read_only
                EntryError.NOT_HAN_ONLY -> R.string.dictionary_error_not_han
                EntryError.UNKNOWN_HAN -> R.string.dictionary_error_unknown_han
                EntryError.WUBI_CODE_MISSING -> R.string.dictionary_error_wubi_missing
                EntryError.JAPANESE_READING -> R.string.dictionary_error_japanese_reading
                EntryError.TOO_LONG -> R.string.dictionary_error_too_long
                EntryError.LETTERS_WORD -> R.string.dictionary_error_letters_word
                EntryError.LETTERS_READING -> R.string.dictionary_error_letters_reading
                EntryError.LETTERS_AMBIGUOUS -> R.string.dictionary_error_letters_ambiguous
                EntryError.NONE, EntryError.FORMAT, EntryError.WRITE_FAILED -> R.string.dictionary_error_write
            }
        )
    }

    fun removal(removal: Removal, kind: WordKind): String {
        val reason = removal.firstReason?.let { error(it, kind) } ?: return context.getString(
            R.string.dictionary_removed,
            removal.removed
        )
        if (removal.removed == 0) return reason
        return context.getString(R.string.dictionary_partly_removed, removal.removed, removal.failed, reason)
    }

    fun problem(problem: FileProblem): String = context.getString(
        when (problem) {
            FileProblem.EMPTY -> R.string.dictionary_problem_empty
            FileProblem.NO_ENTRIES -> R.string.dictionary_problem_no_entries
            FileProblem.UNREADABLE -> R.string.dictionary_problem_unreadable
            FileProblem.TOO_LARGE -> R.string.dictionary_problem_too_large
            FileProblem.WRITE_FAILED -> R.string.dictionary_error_write
            FileProblem.BINARY -> R.string.seed_problem_binary
            FileProblem.TOO_MANY -> R.string.seed_problem_too_many
        }
    )

    fun report(report: ImportReport, kind: WordKind): String {
        val counts = ImportCounts(report.imported, report.skipped, report.failures.size)
        val lines = mutableListOf(importSummary(context.resources, counts, report.files, report.fileProblems.size))
        report.fileProblems.forEach { (file, problem) ->
            lines += context.getString(R.string.dictionary_file_problem, file, problem(problem))
        }
        report.failures.forEach { (file, line) ->
            lines += context.getString(
                R.string.dictionary_failed_line,
                file,
                line.line,
                line.raw,
                error(line.error, kind)
            )
        }
        return lines.joinToString("\n")
    }

    private fun format(kind: WordKind): String = context.getString(
        when (kind) {
            WordKind.PINYIN -> R.string.dictionary_format_pinyin
            WordKind.ENGLISH -> R.string.dictionary_format_english
            WordKind.LATIN -> R.string.dictionary_format_letters
            WordKind.PHRASE -> R.string.dictionary_format_phrases
            WordKind.JAPANESE -> R.string.dictionary_format_japanese
            else -> R.string.dictionary_format_wubi
        }
    )
}

fun exportFileName(resources: Resources, kind: WordKind): String {
    val name = when (kind) {
        WordKind.PINYIN -> R.string.dictionary_file_pinyin
        WordKind.WUBI86 -> R.string.dictionary_file_wubi86
        WordKind.WUBI98 -> R.string.dictionary_file_wubi98
        WordKind.WUBI_NEW_CENTURY -> R.string.dictionary_file_wubi_new_century
        WordKind.ENGLISH -> R.string.dictionary_file_english
        WordKind.LATIN -> R.string.dictionary_file_letters
        WordKind.PHRASE -> R.string.dictionary_file_phrases
        else -> R.string.dictionary_file_japanese
    }
    return resources.getString(R.string.dictionary_file_name, resources.getString(name))
}
