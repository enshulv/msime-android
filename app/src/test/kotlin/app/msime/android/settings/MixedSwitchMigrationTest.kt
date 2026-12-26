/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MixedSwitchMigrationTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    private fun published() = context.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)

    private fun emoji(store: SettingsStore) =
        store.getBool(SettingKeys.GeneralEmojiMixedInput.STORAGE, SettingKeys.GeneralEmojiMixedInput.DEFAULT)

    private fun kaomoji(store: SettingsStore) =
        store.getBool(SettingKeys.GeneralKaomojiMixedInput.STORAGE, SettingKeys.GeneralKaomojiMixedInput.DEFAULT)

    @Test
    fun aChoiceSavedByAnEarlierVersionIsKept() {
        published().edit().putBoolean("opt_mixed_emoji", true).putBoolean("opt_mixed_kaomoji", false).commit()

        val store = SettingsStore(context)

        assertEquals(true, emoji(store))
        assertEquals(false, kaomoji(store))
        assertFalse(published().contains("opt_mixed_emoji"))
        assertFalse(published().contains("opt_mixed_kaomoji"))
    }

    @Test
    fun aLaterChoiceIsNotOverwrittenOnTheNextStart() {
        published().edit().putBoolean("opt_mixed_kaomoji", true).commit()
        SettingsStore(context).setBool(SettingKeys.GeneralKaomojiMixedInput.STORAGE, false)

        assertEquals(false, kaomoji(SettingsStore(context)))
    }

    @Test
    fun someoneWhoNeverChoseStartsWithBothOff() {
        val store = SettingsStore(context)

        assertEquals(false, emoji(store))
        assertEquals(false, kaomoji(store))
    }
}
