/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class SmartPunctuation {
    private var chinese: String? = null
    private var english: String? = null
    private var committedTail: String? = null
    private var committedCursor: Int? = null
    private var cursorReported = false

    fun onPunctuation(ascii: Char, text: String, textBefore: CharSequence?, cursor: Int?) {
        disarm()
        if (text.length != 1 || ",.?!;:".indexOf(ascii) < 0) return
        chinese = text
        english = ascii.toString()
        committedTail = textBefore?.toString()
        committedCursor = cursor
    }

    fun disarm() {
        chinese = null
        cursorReported = false
    }

    fun onSelectionChanged(start: Int, end: Int) {
        val expected = committedCursor ?: return
        if (start == expected && end == expected) {
            cursorReported = true
        } else if (cursorReported) {
            disarm()
        }
    }

    fun takeRewrite(textBefore: CharSequence?): String? {
        val mark = chinese ?: return null
        disarm()
        if (textBefore != null) {
            val now = textBefore.toString()
            val tail = committedTail
            if (!now.endsWith(mark) || (tail != null && now != tail)) return null
        }
        return english
    }
}
