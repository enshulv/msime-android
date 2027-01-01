/*
 * SPDX-License-Identifier: GPL-3.0-only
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
        Triple("opt_mixed_emoji", "mixed_emoji", true),
        Triple("opt_mixed_kaomoji", "general.kaomoji_mixed_input", true),
        Triple(
            "appearance.candidate_window_preedit_shuangpin_quanpin",
            "appearance.candidate_window_preedit_full_pinyin",
            false
        ),
        Triple("show_candidate_comment", "candidate_reading_note", true),
        Triple("quanpin.autocorrect_marker", "quanpin.autocorrect_mark", true),
        Triple("quanpin.autocorrect_transposition", "quanpin.autocorrect_swapped", false),
        Triple("quanpin.autocorrect_neighbor", "quanpin.autocorrect_nearby", false),
        Triple("input.smart_punctuation_space_convert", "input.smart_punctuation_space_to_english", true),
        Triple("key_radius", "android.key_radius", 6),
        Triple("android.toolbar_items", "android.toolbar_order", "settings,trad,clipboard,emoji"),
        Triple("android.toolbar_tools", "android.toolbar_order", "settings,trad,clipboard,emoji")
    )

    private val reopened = listOf(
        "input.smart_punctuation_direct_digit" to "direct_digit_punctuation",
        "input.smart_punctuation_repeat_to_chinese" to "repeat_punctuation_to_chinese",
        "general.emoji_mixed_input" to "mixed_emoji",
        "opt_mixed_emoji" to "mixed_emoji",
        "quanpin.autocorrect_insertion" to "extra_letter_correction",
        "input.wubi_mixed_pinyin" to "wubi_pinyin_mix",
        "input.wubi_code_hint" to "wubi_hint_code",
        "android.handwriting_enabled" to "handwriting_menu",
        "key_border" to "android.key_border"
    )

    @Test
    fun whicheverOldKeysWereSavedExactlyThoseMove() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        val pairs = saved.indices.flatMap { first ->
            (first + 1 until saved.size).map { second -> listOf(saved[first], saved[second]) }
        }
        for (present in listOf(emptyList(), saved) + saved.map(::listOf) + pairs) {
            val edit = prefs.edit().clear()
            for ((old, _, value) in present) {
                when (value) {
                    is Boolean -> edit.putBoolean(old, value)
                    is Int -> edit.putInt(old, value)
                    else -> edit.putString(old, value as String)
                }
            }
            edit.commit()

            SettingsStore(context)

            assertEquals(present.associate { (_, new, value) -> new to value }, prefs.all)
        }
    }

    @Test
    fun theFormerShuangpinSpellingChoiceBecomesOneSwitchPerPlace() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        val old = "input.shuangpin_preedit_mode"
        val field = "appearance.tsf_preedit_shuangpin_quanpin"
        val bar = "appearance.candidate_window_preedit_full_pinyin"
        val style = "appearance.field_preedit_style"

        prefs.edit().clear().putString(old, "quanpin").putBoolean(bar, false).commit()
        SettingsStore(context)
        assertEquals(mapOf(field to true, bar to true), prefs.all)

        prefs.edit().clear().putString(old, "quanpin").putString(style, "raw").commit()
        SettingsStore(context)
        assertEquals(mapOf(field to false, bar to true, style to "raw"), prefs.all)

        prefs.edit().clear().putString(old, "shuangpin").putBoolean(bar, false).commit()
        SettingsStore(context)
        assertEquals(mapOf(bar to false), prefs.all)
    }

    @Test
    fun explicitlyEmptyToolbarSurvivesTheNewFactoryOrder() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        prefs.edit().clear().putString("android.toolbar_tools", "").commit()
        val toolbar = ToolbarSettings(SettingsStore(context))
        assertEquals(emptyList<String>(), toolbar.toolbarItems())
        assertEquals(mapOf("android.toolbar_order" to ""), prefs.all)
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

    @Test
    fun aSwitchSavedBeforeItsDefaultChangedMovesOnceAsItWas() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        for ((old, new) in reopened) {
            for (chosen in listOf(true, false)) {
                prefs.edit().clear().putBoolean(old, chosen).commit()

                SettingsStore(context)
                assertEquals(mapOf(new to chosen), prefs.all)

                prefs.edit().putBoolean(new, !chosen).commit()
                SettingsStore(context)
                assertEquals(mapOf(new to !chosen), prefs.all)
            }
        }
    }

    @Test
    fun aRadiusSavedBeforeItsDefaultChangedKeepsTheNewestChoice() {
        val context = RuntimeEnvironment.getApplication()
        val prefs = context.getSharedPreferences(SettingsStore.PREFS, Context.MODE_PRIVATE)
        for ((saved, kept) in listOf(
            mapOf("android.key_corner_radius" to 4) to 4,
            mapOf("key_radius" to 9, "android.key_corner_radius" to 4) to 4
        )) {
            val edit = prefs.edit().clear()
            saved.forEach { (key, value) -> edit.putInt(key, value) }
            edit.commit()

            SettingsStore(context)

            assertEquals(mapOf("android.key_radius" to kept), prefs.all)
        }
    }
}
