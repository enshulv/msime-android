/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo

object EditorTraits {
    fun isPassword(inputType: Int): Boolean = (inputType and InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0 ||
        (inputType and InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD) != 0 ||
        (inputType and InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD) != 0

    fun enterIcon(inputType: Int, imeOptions: Int): String {
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        return if (action == EditorInfo.IME_ACTION_SEARCH ||
            (inputType and InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT) != 0
        ) {
            "search"
        } else if (action == EditorInfo.IME_ACTION_SEND) {
            "send"
        } else if (action == EditorInfo.IME_ACTION_NEXT) {
            "next"
        } else if (action == EditorInfo.IME_ACTION_GO) {
            "go"
        } else {
            "enter"
        }
    }
}
