/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MovedKeysTest {
    private val saved: List<Triple<String, String, Any>> = listOf(
        Triple("clipboard_enabled", "utility.clipboard_history", true),
        Triple("appearance.inline_preedit_style", "appearance.field_preedit_style", "raw"),
        Triple("appearance.tsf_preedit_style", "appearance.field_preedit_style", "pinyin"),
        Triple("opt_mixed_emoji", "general.emoji_mixed_input", true),
        Triple("opt_mixed_kaomoji", "general.kaomoji_mixed_input", true),
        Triple(
            "appearance.candidate_window_preedit_shuangpin_quanpin",
            "appearance.candidate_window_preedit_full_pinyin",
            false
        ),
        Triple("show_candidate_comment", "candidate_reading_note", true),
        Triple("quanpin.autocorrect_transposition", "quanpin.autocorrect_swapped", false),
        Triple("quanpin.autocorrect_neighbor", "quanpin.autocorrect_nearby", false),
        Triple("quanpin.autocorrect_marker", "quanpin.autocorrect_mark", true),
        Triple("input.smart_punctuation_space_convert", "input.smart_punctuation_space_to_english", true)
    )

    @Test
    fun whicheverOldKeysWereSavedExactlyThoseMove() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        for (chosen in 0 until (1 shl saved.size)) {
            val present = saved.filterIndexed { index, _ -> chosen and (1 shl index) != 0 }
            val edit = prefs.edit().clear()
            for ((old, _, value) in present) {
                if (value is Boolean) edit.putBoolean(old, value) else edit.putString(old, value as String)
            }
            edit.commit()

            SettingsStore(context)

            assertEquals(present.associate { (_, new, value) -> new to value }, prefs.all)
        }
    }

    @Test
    fun anOldKeySavedBesideTheNewOneWins() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        prefs.edit().clear()
            .putString("appearance.tsf_preedit_style", "pinyin")
            .putString("appearance.field_preedit_style", "empty")
            .putBoolean("clipboard_enabled", false)
            .putBoolean("utility.clipboard_history", true)
            .commit()

        SettingsStore(context)

        assertEquals(
            mapOf("appearance.field_preedit_style" to "pinyin", "utility.clipboard_history" to false),
            prefs.all
        )
    }
}
