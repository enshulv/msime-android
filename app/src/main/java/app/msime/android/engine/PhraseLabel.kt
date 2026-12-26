/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

private const val LONGEST_SHOWN = 199
private const val KEPT_WHEN_CUT = 32

fun phraseLabel(text: String): String {
    val line = text.substringBefore('\n')
    val shown = if (line.codePointCount(0, line.length) > LONGEST_SHOWN) {
        line.substring(0, line.offsetByCodePoints(0, KEPT_WHEN_CUT)) + "…"
    } else {
        line
    }
    return if (line.length < text.length) "$shown↵" else shown
}
