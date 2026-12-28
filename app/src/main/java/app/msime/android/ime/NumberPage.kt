/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.inputmethod.EditorInfo
import app.msime.android.keyboard.KeyboardLayout

class NumberPage : KeyboardFeature {
    private var open = false

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) {
        if (!restarting) open = false
    }

    override fun inputViewFinished() {
        open = false
    }

    fun open() {
        open = true
    }

    fun close() {
        open = false
    }

    fun over(letters: KeyboardLayout): KeyboardLayout =
        if (open) KeyboardLayout.NUMBER_PAGE.asTallAs(letters) else letters
}
