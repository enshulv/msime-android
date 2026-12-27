/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

private const val OFFSET = 0xFEE0
private val ASCII_FORMS = '!'..'~'
private val FULL_WIDTH_FORMS = ASCII_FORMS.first + OFFSET..ASCII_FORMS.last + OFFSET

fun fullWidthOf(char: Char): Char = if (char in ASCII_FORMS) char + OFFSET else char

fun halfWidthOf(char: Char): Char = if (char in FULL_WIDTH_FORMS) char - OFFSET else char
