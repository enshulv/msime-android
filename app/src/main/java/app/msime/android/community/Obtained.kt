/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import app.msime.android.data.Tally
import app.msime.android.skin.SkinLibrary

interface PhraseStore {
    fun texts(): Set<String>

    fun add(texts: List<String>): Tally?
}

interface DictionaryStore {
    fun revisions(): Map<String, Long>

    fun install(work: ResourceWork): DictionaryInstall
}

enum class Holding { MISSING, HELD, OUTDATED }

data class Held(val skins: Set<String>, val phrases: Set<String>, val dictionaries: Map<String, Long>) {
    fun of(work: Work): Holding = when (work) {
        is SkinWork -> held(work.id.lowercase() in skins)

        is ResourceWork -> when (val content = work.content) {
            is ResourceContent.Words -> when (dictionaries[work.id]) {
                null -> Holding.MISSING
                work.revision -> Holding.HELD
                else -> Holding.OUTDATED
            }

            is ResourceContent.Phrases -> held(phrases.containsAll(content.texts))
        }
    }

    private fun held(there: Boolean) = if (there) Holding.HELD else Holding.MISSING

    companion object {
        fun of(skins: SkinLibrary, phrases: PhraseStore, dictionaries: DictionaryStore): Held = Held(
            skins.list().mapTo(HashSet()) { it.id.lowercase() },
            phrases.texts(),
            dictionaries.revisions()
        )
    }
}
