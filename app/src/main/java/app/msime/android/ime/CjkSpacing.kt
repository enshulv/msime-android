/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

object CjkSpacing {
    private const val MAX_UNITS = 1024

    fun pad(text: String, before: String, after: String): String {
        if (text.isEmpty() || text.length > MAX_UNITS) return text
        val leading = if (before.isNotEmpty() && meet(before.codePointBefore(before.length), text.codePointAt(0))) {
            " "
        } else {
            ""
        }
        val trailing = if (after.isNotEmpty() && meet(text.codePointBefore(text.length), after.codePointAt(0))) {
            " "
        } else {
            ""
        }
        return leading + text + trailing
    }

    private fun meet(left: Int, right: Int): Boolean = (isHan(left) && isWord(right)) || (isWord(left) && isHan(right))

    private fun isHan(point: Int): Boolean = Character.UnicodeScript.of(point) == Character.UnicodeScript.HAN

    private fun isWord(point: Int): Boolean = point < 128 && Character.isLetterOrDigit(point)
}
