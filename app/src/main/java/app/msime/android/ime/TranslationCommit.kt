/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.services.translation.VisibleCandidate

sealed interface TranslationAction {
    object PassThrough : TranslationAction

    object Ignore : TranslationAction

    data class Commit(val text: String) : TranslationAction

    data class Choose(val senses: List<String>) : TranslationAction
}

class TranslationCommit(private val enabled: () -> Boolean, private val senses: (VisibleCandidate) -> List<String>) {
    var choosing: List<String>? = null
        private set

    fun translate(visible: List<VisibleCandidate>, index: Int): TranslationAction {
        if (!enabled() || visible.isEmpty()) return TranslationAction.PassThrough
        val found = visible.getOrNull(index)?.let(senses).orEmpty()
        return when (found.size) {
            0 -> TranslationAction.Ignore

            1 -> TranslationAction.Commit(found.single())

            else -> {
                choosing = found
                TranslationAction.Choose(found)
            }
        }
    }

    fun pick(index: Int): String? = choosing?.getOrNull(index)?.also { choosing = null }

    fun dismiss() {
        choosing = null
    }
}
