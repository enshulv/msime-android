/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

enum class LayoutErrorCode(val id: Int) {
    FILE_TOO_LARGE(1),
    SYNTAX(2),
    ZERO_INITIAL_CLASH(3),
    SYLLABLE_UNREADABLE(4),
    SYLLABLE_MISREAD(5),
    MORE_SYLLABLES_WRONG(6),
    UNKNOWN_TABLE(7),
    UNKNOWN_FIELD(8),
    UNKNOWN_INITIAL(9),
    UNKNOWN_FINAL(10),
    UNKNOWN_ZERO_INITIAL(11),
    INITIAL_MISSING(12),
    INITIAL_NOT_A_LETTER(13),
    INITIAL_CLASH(14),
    FINALS_MISSING(15),
    FINAL_BAD_KEY(16),
    ZERO_RULE_MISSING(17),
    ZERO_RULE_BAD(18),
    ZERO_CODE_LENGTH(19);

    companion object {
        fun problem(line: String): ImportProblem.Layout {
            val parts = line.split('\t')
            val id = parts.first().toInt()
            return ImportProblem.Layout(values().first { it.id == id }, parts.drop(1))
        }
    }
}
