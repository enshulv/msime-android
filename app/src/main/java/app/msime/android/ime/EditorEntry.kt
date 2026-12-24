/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class EditorEntry(private val languages: LanguageState, private val clear: () -> Unit) {
    fun enter(inputType: Int, restarting: Boolean) {
        val password = EditorTraits.isPassword(inputType)
        languages.enter(password, restarting)
        if (password) clear()
    }
}
