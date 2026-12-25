/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageStateTest {
    private val context = FakeContext()
    private val settings = SettingsStore(context)
    private val languages = LanguageState(settings)

    @Test
    fun aPasswordFieldStartsInDirectEnglish() {
        languages.enter(password = true, restarting = false)
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.mode)
        assertTrue(languages.direct)
    }

    @Test
    fun leavingAPasswordFieldRestoresTheSavedLanguage() {
        languages.enter(password = true, restarting = false)
        languages.enter(password = false, restarting = false)
        assertEquals(MsimeEngine.MODE_CHINESE, languages.mode)
        assertFalse(languages.direct)
        settings.setBool("japanese_mode", true)
        assertEquals(MsimeEngine.MODE_JAPANESE, languages.refresh())
    }
}
