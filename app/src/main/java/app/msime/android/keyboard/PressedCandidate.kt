/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.core.MsimeEngine

internal class PressedCandidate private constructor(private val index: Int, private val word: String) {
    fun indexIn(candidates: List<MsimeEngine.Candidate>): Int {
        if (candidates.getOrNull(index)?.text == word) return index
        return candidates.indices.filter { candidates[it].text == word }.singleOrNull() ?: -1
    }

    companion object {
        fun at(candidates: List<MsimeEngine.Candidate>, index: Int): PressedCandidate? =
            candidates.getOrNull(index)?.let { PressedCandidate(index, it.text) }
    }
}
