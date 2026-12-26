/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeechLocaleTest {
    @Test
    fun theVoiceFollowsTheScriptOfTheCandidate() {
        assertEquals(Locale.CHINESE, speechLocale("你好"))
        assertEquals(Locale.CHINESE, speechLocale("T恤"))
        assertEquals(Locale.JAPANESE, speechLocale("日本の"))
        assertEquals(Locale.JAPANESE, speechLocale("カナ"))
        assertEquals(Locale.ENGLISH, speechLocale("hello"))
    }
}
