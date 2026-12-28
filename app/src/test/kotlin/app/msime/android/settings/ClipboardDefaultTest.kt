/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ClipboardDefaultTest {
    private val context = FakeContext()

    private fun saved() = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)

    @Test
    fun nothingIsRecordedUntilTheUserTurnsItOn() {
        assertFalse(SettingsStore(context).clipboardEnabled())
    }

    @Test
    fun anInstallThatNeverSetTheSwitchStaysOffAfterAnUpdate() {
        saved().edit().putInt("chinese_scheme", 0).apply()

        assertFalse(SettingsStore(context).clipboardEnabled())
        assertFalse(saved().contains("utility.clipboard_history"))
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

    @Test
    fun aSettingsFileStillTurnsItOn() {
        val store = SettingsStore(context)
        val consent = SettingsRewrite { change -> change() }

        SettingsTransfer(store, consent).restore("""{"utility.clipboard_history":true}""")

        assertTrue(store.clipboardEnabled())
    }

    @Test
    fun facesSavedUnderTheOldKeysComeAlongEitherWay() {
        val published = listOf(
            "opt_mixed_emoji" to SettingKeys.GeneralEmojiMixedInput,
            "opt_mixed_kaomoji" to SettingKeys.GeneralKaomojiMixedInput
        )
        for ((old, current) in published) {
            for (chosen in listOf(true, false)) {
                saved().edit().clear().putBoolean(old, chosen).apply()

                assertEquals(chosen, SettingsStore(context).read(current))
                assertFalse(saved().contains(old))
            }
        }
        saved().edit().clear().apply()
        assertFalse(SettingsStore(context).read(SettingKeys.GeneralKaomojiMixedInput))
    }
}
