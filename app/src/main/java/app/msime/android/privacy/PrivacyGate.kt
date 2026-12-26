/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.privacy

import android.text.InputType
import android.view.inputmethod.EditorInfo

sealed interface RecordPermit {
    val current: Boolean
}

private class Granted(private val gate: PrivacyGate) : RecordPermit {
    override val current: Boolean
        get() = !gate.sensitive
}

class PrivacyGate {
    var sensitive = false
        private set
    var editing = false
        private set

    val showsContent: Boolean
        get() = editing && !sensitive

    fun onEditor(inputType: Int, imeOptions: Int) {
        editing = true
        sensitive = isPasswordField(inputType) ||
            imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    }

    private val granted: RecordPermit by lazy { Granted(this) }

    fun permit(): RecordPermit? = if (sensitive) null else granted

    fun onEditorFinished() {
        sensitive = false
        editing = false
    }
}

fun isPasswordField(inputType: Int): Boolean {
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
