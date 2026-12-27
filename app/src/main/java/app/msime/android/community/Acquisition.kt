/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.community

import app.msime.android.data.Tally
import app.msime.android.skin.SkinLibrary
import java.io.IOException

sealed interface Outcome {
    data object Done : Outcome

    data class Taken(val tally: Tally) : Outcome

    data object Full : Outcome

    data object Storage : Outcome

    data object NotPinyin : Outcome

    data class Failed(val error: CommunityError) : Outcome
}

class Acquisition(
    private val api: CommunityApi,
    private val skins: SkinLibrary,
    private val phrases: PhraseStore,
    private val dictionaries: DictionaryStore
) {
    fun skin(work: SkinWork): Outcome = when (val answer = api.downloadSkin(work.id)) {
        is Answer.Failed -> Outcome.Failed(answer.error)

        is Answer.Got -> stored {
            if (skins.save(work.name, answer.value, work.id) ==
                null
            ) {
                Outcome.Full
            } else {
                Outcome.Done
            }
        }
    }

    fun phrases(work: ResourceWork): Outcome {
        val content = work.content as? ResourceContent.Phrases ?: return Outcome.Failed(CommunityError.BAD_RESPONSE)
        return stored {
            val held = phrases.texts()
            val missing = content.texts.filterNot { it in held }
            val present = content.texts.size - missing.size
            val written = if (missing.isEmpty()) Tally(0, 0, 0) else phrases.add(missing)
            written?.let { Outcome.Taken(it.copy(present = it.present + present)) } ?: Outcome.Storage
        }
    }

    fun dictionary(work: ResourceWork): Outcome = stored {
        when (val installed = dictionaries.install(work)) {
            is DictionaryInstall.Installed -> Outcome.Taken(installed.tally)
            DictionaryInstall.NotPinyin -> Outcome.NotPinyin
            DictionaryInstall.Failed -> Outcome.Storage
        }
    }

    private fun stored(write: () -> Outcome): Outcome = try {
        write()
    } catch (e: IOException) {
        Outcome.Storage
    }
}
