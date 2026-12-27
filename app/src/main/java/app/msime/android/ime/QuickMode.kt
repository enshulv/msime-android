/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R

enum class ModeKeyboardRule { LETTERS, DATE_TIME, NUMBERS_FROM_MENU }

enum class SwipedHints { CODE, TEXT }

enum class Recording { RECENT, UNRECORDED }

enum class QuickMode(
    val letter: Char,
    val title: Int,
    val japaneseTitle: Int,
    val example: Int,
    val keyboard: ModeKeyboardRule,
    val hints: SwipedHints,
    val recording: Recording
) {
    QUICK_PHRASE(
        'K',
        R.string.quick_phrases,
        R.string.quick_phrases,
        R.string.quick_phrases_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.UNRECORDED
    ),
    DATE_TIME(
        'T',
        R.string.quick_date,
        R.string.quick_date,
        R.string.quick_date_example,
        ModeKeyboardRule.DATE_TIME,
        SwipedHints.CODE,
        Recording.UNRECORDED
    ),
    RADICAL(
        'U',
        R.string.quick_split,
        R.string.quick_split,
        R.string.quick_split_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.UNRECORDED
    ),
    EMOJI(
        'E',
        R.string.quick_emoji,
        R.string.quick_emoji,
        R.string.quick_emoji_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.RECENT
    ),
    KAOMOJI(
        'M',
        R.string.quick_kaomoji,
        R.string.quick_kaomoji,
        R.string.quick_kaomoji_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.RECENT
    ),
    SYMBOL(
        'S',
        R.string.quick_symbols,
        R.string.quick_symbols,
        R.string.quick_symbols_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.RECENT
    ),
    SUPER_JIANPIN(
        'J',
        R.string.quick_abbreviation,
        R.string.quick_abbreviation,
        R.string.quick_abbreviation_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.UNRECORDED
    ),
    TEMPORARY_ENGLISH(
        'Y',
        R.string.quick_english,
        R.string.quick_english,
        R.string.quick_english_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.UNRECORDED
    ),
    TEMPORARY_JAPANESE(
        'R',
        R.string.quick_japanese,
        R.string.quick_temporary_pinyin,
        R.string.quick_japanese_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.UNRECORDED
    ),
    NUMBERS(
        'V',
        R.string.quick_numbers,
        R.string.quick_numbers,
        R.string.quick_numbers_example,
        ModeKeyboardRule.NUMBERS_FROM_MENU,
        SwipedHints.CODE,
        Recording.UNRECORDED
    ),
    COMMAND(
        '/',
        R.string.quick_commands,
        R.string.quick_commands,
        R.string.quick_commands_example,
        ModeKeyboardRule.LETTERS,
        SwipedHints.TEXT,
        Recording.UNRECORDED
    );

    companion object {
        fun of(letter: Char?): QuickMode? = entries.firstOrNull { it.letter == letter }
    }
}
