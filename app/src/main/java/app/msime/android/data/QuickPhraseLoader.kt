/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

class QuickPhraseLoader(val stored: () -> String?, val import: (String) -> Boolean, val drop: () -> Unit) {
    fun load() {
        val raw = stored()
        if (!raw.isNullOrEmpty() && import(raw)) drop()
    }
}
