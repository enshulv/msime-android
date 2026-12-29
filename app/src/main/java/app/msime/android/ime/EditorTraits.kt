/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.R
import app.msime.android.privacy.isPasswordField

enum class TextPolicy { FULL, NO_REWRITE, LITERAL }

object EditorTraits {
    private const val ADDRESS_SYMBOLS = ".@/:-_"
    private const val DIGITS = "0123456789"

    fun isAddress(inputType: Int): Boolean {
        if (inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT) return false
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return variation == InputType.TYPE_TEXT_VARIATION_URI ||
            variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
    }

    private fun isMailAddress(inputType: Int): Boolean =
        isAddress(inputType) && inputType and InputType.TYPE_MASK_VARIATION != InputType.TYPE_TEXT_VARIATION_URI

    fun addressBreaks(inputType: Int): String = when {
        !isAddress(inputType) -> ""
        isMailAddress(inputType) -> ADDRESS_SYMBOLS + DIGITS
        else -> ADDRESS_SYMBOLS
    }

    fun textPolicy(inputType: Int): TextPolicy {
        val address = isAddress(inputType)
        return when {
            inputType and InputType.TYPE_MASK_CLASS != InputType.TYPE_CLASS_TEXT -> TextPolicy.LITERAL
            isPasswordField(inputType) || address -> TextPolicy.LITERAL
            inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0 -> TextPolicy.NO_REWRITE
            else -> TextPolicy.FULL
        }
    }

    fun takesAutoCapital(inputType: Int): Boolean =
        inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
            !isPasswordField(inputType) && !isAddress(inputType)

    fun takesNewline(inputType: Int): Boolean = inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT &&
        inputType and (InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE) != 0

    fun isNumeric(inputType: Int): Boolean {
        val type = inputType and InputType.TYPE_MASK_CLASS
        return type == InputType.TYPE_CLASS_NUMBER ||
            type == InputType.TYPE_CLASS_PHONE ||
            type == InputType.TYPE_CLASS_DATETIME
    }

    private fun isWebEditText(inputType: Int): Boolean =
        inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION) ==
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT

    fun enterAction(imeOptions: Int): Int? {
        if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
        val action = imeOptions and EditorInfo.IME_MASK_ACTION
        return action.takeIf { it != EditorInfo.IME_ACTION_NONE && it != EditorInfo.IME_ACTION_UNSPECIFIED }
    }

    fun enterWord(info: EditorInfo?): Int? = when (info?.let { enterAction(it.imeOptions) }) {
        EditorInfo.IME_ACTION_SEARCH -> R.string.key_spoken_search
        EditorInfo.IME_ACTION_SEND -> R.string.key_spoken_send
        EditorInfo.IME_ACTION_GO -> R.string.key_spoken_go
        EditorInfo.IME_ACTION_DONE -> R.string.key_spoken_done
        EditorInfo.IME_ACTION_NEXT -> R.string.key_spoken_next
        else -> null
    }

    fun enterIcon(info: EditorInfo?): String = info?.let { enterIcon(it.inputType, it.imeOptions) } ?: "enter"

    fun enterIcon(inputType: Int, imeOptions: Int): String {
        if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "enter"
        val action = enterAction(imeOptions)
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
