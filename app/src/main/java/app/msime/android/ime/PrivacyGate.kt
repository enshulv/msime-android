/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.inputmethod.EditorInfo

class PrivacyGate {
    var sensitive = false
        private set
    var editing = false
        private set

    val showsContent: Boolean
        get() = editing && !sensitive

    fun onEditor(inputType: Int, imeOptions: Int) {
        editing = true
        sensitive = EditorTraits.isPassword(inputType) ||
            imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
    }

    fun allowsLearning(enabled: Boolean): Boolean = enabled && !sensitive

    fun onEditorFinished() {
        sensitive = false
        editing = false
    }
}
