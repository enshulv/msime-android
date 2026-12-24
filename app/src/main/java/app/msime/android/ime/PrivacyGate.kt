/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class PrivacyGate {
    var sensitive = false
        private set

    @Suppress("UNUSED_PARAMETER")
    fun onEditor(inputType: Int, imeOptions: Int) {
        sensitive = false
    }

    fun onEditorFinished() {
        sensitive = false
    }
}
