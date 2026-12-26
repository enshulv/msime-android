/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryJapaneseDefaultTest {
    private val context = FakeContext()
    private val store = SettingsStore(context)

    private fun enabled() = store.getBool(SettingKeys.UtilityRMode.STORAGE, SettingKeys.UtilityRMode.DEFAULT)

    @Test
    fun aStoredChoiceUnderTheSameKeyStillWinsOverTheNewDefault() {
        context.getSharedPreferences("msime_settings", 0).edit().putBoolean("utility.r_mode", true).apply()

        assertEquals("utility.r_mode", SettingKeys.UtilityRMode.STORAGE)
        assertTrue(enabled())
    }

    @Test
    fun aFreshInstallLeavesTemporaryJapaneseOff() {
        assertFalse(enabled())
    }
}
