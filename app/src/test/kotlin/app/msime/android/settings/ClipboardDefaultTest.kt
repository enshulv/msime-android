/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ClipboardDefaultTest {
    private val context = FakeContext()

    private fun saved() = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)

    @Test
    fun nothingIsRecordedUntilTheUserTurnsItOn() {
        assertFalse(SettingsStore(context).clipboardEnabled())
    }

    @Test
    fun aChoiceSavedUnderTheOldKeyComesAlong() {
        for (chosen in listOf(true, false)) {
            saved().edit().clear().putBoolean("clipboard_enabled", chosen).apply()

            assertEquals(chosen, SettingsStore(context).clipboardEnabled())
            assertFalse(saved().contains("clipboard_enabled"))
            assertEquals(chosen, SettingsStore(context).clipboardEnabled())
        }
    }
}
