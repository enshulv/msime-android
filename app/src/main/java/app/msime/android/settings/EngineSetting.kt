/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

class EngineSetting(
    val key: String,
    val storage: String,
    private val default: Any,
    val choices: List<String> = emptyList()
) {
    fun read(stored: Any?): Any = when (default) {
        is Boolean -> if (stored as? Boolean ?: default) 1 else 0
        is Int -> stored as? Int ?: default
        else -> if (choices.isEmpty()) stored as? String ?: default else index(stored)
    }

    private fun index(stored: Any?): Int = choices.indexOf(stored).takeIf { it >= 0 } ?: choices.indexOf(default)
}
