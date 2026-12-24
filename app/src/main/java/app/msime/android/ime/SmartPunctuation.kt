/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class SmartPunctuation {
    private var chinese: String? = null
    private var english: String? = null
    private var pending = false

    @Suppress("UNUSED_PARAMETER")
    fun onPunctuation(ascii: Char, text: String, textBefore: CharSequence?, cursor: Int?) {
        chinese = null
        english = null
        if (text.length == 1 && ",.?!;:".indexOf(ascii) >= 0) {
            chinese = text
            english = ascii.toString()
        }
        pending = chinese != null
    }

    fun disarm() = Unit

    @Suppress("UNUSED_PARAMETER")
    fun onSelectionChanged(start: Int, end: Int) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun takeRewrite(textBefore: CharSequence?): String? {
        if (!pending || chinese == null) return null
        pending = false
        return english
    }
}
