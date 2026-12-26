/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo

object EditorTraits {
    fun isPassword(inputType: Int): Boolean {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD

            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD

            else -> false
        }
    }

    fun isNumeric(inputType: Int): Boolean {
        val type = inputType and InputType.TYPE_MASK_CLASS
        return type == InputType.TYPE_CLASS_NUMBER ||
            type == InputType.TYPE_CLASS_PHONE ||
            type == InputType.TYPE_CLASS_DATETIME
    }

    fun isAddress(inputType: Int): Boolean {
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_URI ||
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
    }

    private fun isWebEditText(inputType: Int): Boolean =
        inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION) ==
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT

    fun enterIcon(inputType: Int, imeOptions: Int): String {
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        return if (action == EditorInfo.IME_ACTION_SEARCH || isWebEditText(inputType)) {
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
