/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.services.translation

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageGuessTest {
    @Test
    fun theScriptDecidesTheLanguage() {
        val expected = mapOf(
            "今天很冷" to "zh",
            "今日は寒い" to "ja",
            "추워요" to "ko",
            "หนาว" to "th",
            "холодно" to "ru",
            "Trời lạnh lắm" to "vi",
            "It is cold" to "en",
            "Il fait très froid" to "en",
            "2026 😀 !?" to null,
            "" to null
        )
        assertEquals(expected, expected.mapValues { guessLanguage(it.key) })
    }

    @Test
    fun aFewLatinLettersInChineseTextDoNotMakeItEnglish() = assertEquals("zh", guessLanguage("用 WiFi 上网"))
}
