/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TranslateLanguagesTest {
    private val languages = TranslateLanguages(SettingsStore(RuntimeEnvironment.getApplication()))
    private val pair get() = languages.original to languages.target

    @Test
    fun anythingIsHeardAndTurnedIntoEnglishAtFirst() = assertEquals("auto" to "en", pair)

    @Test
    fun choosingTheOtherSidesLanguageSwapsBothSides() {
        languages.from("ja")
        languages.to("ja")
        assertEquals("en" to "ja", pair)
        languages.from("ja")
        assertEquals("ja" to "en", pair)
    }

    @Test
    fun aDetectedSourceStaysDetectedWhateverTheTarget() {
        languages.to("zh")
        assertEquals("auto" to "zh", pair)
        languages.from("zh")
        assertEquals("zh" to "en", pair)
    }

    @Test
    fun swappingADetectedSourceUsesWhatWasHeard() {
        languages.swap("ja")
        assertEquals("en" to "ja", pair)
    }

    @Test
    fun swappingWithNothingHeardFallsBackToChineseOrEnglish() {
        languages.swap(null)
        assertEquals("en" to "zh", pair)
        languages.from("auto")
        languages.swap("zh")
        assertEquals("zh" to "en", pair)
    }
}
