/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.content.Context
import app.msime.android.settings.RecentItems as StoredLists

class RecentItems(context: Context, private val allowed: () -> Boolean) {
    private val stored = StoredLists(context)

    fun record(text: String) {
        if (allowed()) stored.add(COMBINED, text)
    }

    fun list(): List<String> = (listOf(COMBINED) + LISTS_BEFORE_COMBINING)
        .flatMap(stored::list)
        .distinct()
        .take(LIMIT)

    private companion object {
        const val COMBINED = "recent"
        val LISTS_BEFORE_COMBINING = listOf("emoji", "symbol")
        const val LIMIT = 48
    }
}
