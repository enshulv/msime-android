/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.candidates

import app.msime.android.candidates.CandidateMenuItem.LOOK_UP
import app.msime.android.candidates.CandidateMenuItem.SPEAK
import app.msime.android.candidates.CandidateMenuItem.TRANSLATE
import org.junit.Assert.assertEquals
import org.junit.Test

class CandidateMenuTest {
    private fun menu(
        source: String,
        inDictionary: Boolean = true,
        translating: Boolean = true,
        speech: Boolean = true,
        sensitive: Boolean = false
    ) = candidateMenu(source, inDictionary, translating, speech, sensitive)

    @Test
    fun aWordOffersEveryExtraInTheSpecifiedOrder() {
        for (source in listOf("quanpin", "sentence", "raw", "phrase", "cloud", "ai")) {
            assertEquals(source, listOf(LOOK_UP, TRANSLATE, SPEAK), menu(source))
        }
    }

    @Test
    fun itemsAppearOnlyWhenTheyApply() {
        assertEquals(emptyList<CandidateMenuItem>(), menu("quanpin", false, false, false))
    }

    @Test
    fun sensitiveFieldsAreNeverReadAloud() {
        assertEquals(listOf(LOOK_UP, TRANSLATE), menu("quanpin", sensitive = true))
    }

    @Test
    fun locallyGeneratedCandidatesOnlySpeak() {
        for (source in listOf("datetime", "vmode", "emoji", "kaomoji", "symbol")) {
            assertEquals(source, listOf(SPEAK), menu(source))
        }
    }
}
