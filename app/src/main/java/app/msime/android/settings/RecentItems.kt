/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context
import app.msime.android.privacy.RecordPermit

class RecentItems(private val context: Context) {
    private val prefs
        get() = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(kind: String): List<String> =
        prefs.getString(kind, "").orEmpty().split(SEPARATOR).filter { it.isNotEmpty() }

    fun add(permit: RecordPermit, kind: String, text: String) {
        if (!permit.current || text.isEmpty()) return
        val items = (listOf(text) + (list(kind) - text)).take(LIMIT)
        prefs.edit().putString(kind, items.joinToString(SEPARATOR)).apply()
    }

    fun adopt(kind: String, older: List<String>) {
        val items = (list(kind) + older).filter { it.isNotEmpty() }.distinct().take(LIMIT)
        prefs.edit().putString(kind, items.joinToString(SEPARATOR)).apply()
    }

    fun clear() = prefs.edit().clear().apply()

    fun persist(): Boolean = prefs.edit().commit()

    private companion object {
        const val PREFS = "msime_recent"
        const val SEPARATOR = "\u001f"
        const val LIMIT = 48
    }
}
