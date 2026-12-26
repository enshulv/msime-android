/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class WrongTypedSettingsServiceTest {
    @Test
    fun theKeyboardStartsAndTypesWhenEveryStoredSettingHasTheWrongType() {
        val editor = settingsPreferences().edit()
        for (entry in SettingCatalog.entries) {
            if (entry.storage.isEmpty()) continue
            val control = entry.control
            val storedAsBool = control is SettingControl.Switch ||
                (control is SettingControl.Choice && control.values.all { it is Boolean })
            if (storedAsBool) {
                editor.putString(entry.storage, "broken")
            } else {
                editor.putBoolean(entry.storage, true)
            }
        }
        for (key in listOf(SettingsStore.K_ENGLISH_MODE, SettingsStore.K_STATS_CHARS, SettingsStore.K_STATS_MS)) {
            editor.putString(key, "broken")
        }
        editor.putBoolean(SettingsStore.K_QUICK_PHRASES, true)
        editor.commit()

        val harness = ServiceHarness()
        harness.type("ni")
        harness.press(KeyAction.Space)

        assertTrue(harness.committed.toString(), harness.committed.any { it == "你" })
    }
}
