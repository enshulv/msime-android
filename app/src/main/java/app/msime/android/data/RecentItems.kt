/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.content.Context
import app.msime.android.privacy.RecordPermit
import app.msime.android.settings.RecentItems as StoredLists

class RecentItems(context: Context) {
    private val stored = StoredLists(context)

    fun record(permit: RecordPermit, text: String) = stored.add(permit, COMBINED, text)

    fun recordSymbol(permit: RecordPermit, text: String) {
        record(permit, text)
        stored.add(permit, SYMBOLS, text)
    }

    fun symbols(): List<String> = listOf(SYMBOLS, "symbol").flatMap(stored::list).distinct().take(LIMIT)

    fun clear() = stored.clear()

    fun list(): List<String> = (listOf(COMBINED) + LISTS_BEFORE_COMBINING)
        .flatMap(stored::list)
        .distinct()
        .take(LIMIT)

    private companion object {
        const val COMBINED = "recent"
        const val SYMBOLS = "marks"
        val LISTS_BEFORE_COMBINING = listOf("emoji", "symbol")
        const val LIMIT = 48
    }
}
