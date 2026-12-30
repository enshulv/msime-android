/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

internal class PressedCandidate private constructor(private val index: Int, private val word: String) {
    fun indexIn(count: Int, wordAt: (Int) -> String): Int {
        if (index < count && wordAt(index) == word) return index
        return (0 until count).filter { wordAt(it) == word }.singleOrNull() ?: -1
    }

    companion object {
        fun at(index: Int, word: String?): PressedCandidate? = word?.let { PressedCandidate(index, it) }
    }
}
