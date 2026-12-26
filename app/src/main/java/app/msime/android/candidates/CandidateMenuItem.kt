/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.candidates

import app.msime.android.data.SourceUse
import app.msime.android.data.usedAs

enum class CandidateMenuItem { LOOK_UP, TRANSLATE, SPEAK }

fun candidateMenu(
    source: String,
    inDictionary: Boolean,
    translationEnabled: Boolean,
    speechAvailable: Boolean,
    sensitive: Boolean
): List<CandidateMenuItem> {
    val generated = source.usedAs(SourceUse.GENERATED)
    return listOfNotNull(
        CandidateMenuItem.LOOK_UP.takeIf { inDictionary && !generated },
        CandidateMenuItem.TRANSLATE.takeIf { translationEnabled && !generated },
        CandidateMenuItem.SPEAK.takeIf { speechAvailable && !sensitive }
    )
}
