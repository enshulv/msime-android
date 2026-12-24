/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

class QuickPhraseLoader(
    val current: () -> Array<String>,
    val add: (String, String) -> Unit,
    val remove: (String) -> Unit
) {
    fun load(raw: String?) {
        for (phrase in current()) remove(phrase.substringAfter('\t'))
        if (raw.isNullOrEmpty()) return
        for (line in raw.split('\n')) {
            if (line.isEmpty()) continue
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2) add(parts[0], parts[1])
        }
    }
}
