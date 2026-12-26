/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

object ChineseMarks {
    private val faces = mapOf(
        ',' to "，", '.' to "。", '?' to "？", '!' to "！", ';' to "；", ':' to "：",
        '"' to "“", '\'' to "‘", '\\' to "、",
        '(' to "（", ')' to "）", '[' to "【", ']' to "】", '<' to "《", '>' to "》"
    )

    fun ascii(symbol: String): Char? = symbol.singleOrNull()?.takeIf { it in faces }

    fun face(symbol: String): String = ascii(symbol)?.let(faces::get) ?: symbol
}
