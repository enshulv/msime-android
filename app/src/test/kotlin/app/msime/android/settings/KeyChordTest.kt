/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.view.KeyEvent
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyChordTest {
    private val settings = SettingsStore(FakeContext())

    @Test
    fun parsesControlAndControlShiftCombinations() {
        val table = mapOf(
            "Ctrl+Period" to KeyChord(false, KeyEvent.KEYCODE_PERIOD),
            "Ctrl+Shift+Space" to KeyChord(true, KeyEvent.KEYCODE_SPACE),
            "Ctrl+Shift+KeyE" to KeyChord(true, KeyEvent.KEYCODE_E),
            "Ctrl+KeyA" to KeyChord(false, KeyEvent.KEYCODE_A),
            "Ctrl+KeyZ" to KeyChord(false, KeyEvent.KEYCODE_Z),
            "Ctrl+Digit0" to KeyChord(false, KeyEvent.KEYCODE_0),
            "Ctrl+Digit9" to KeyChord(false, KeyEvent.KEYCODE_9),
            "Ctrl+Shift+Semicolon" to KeyChord(true, KeyEvent.KEYCODE_SEMICOLON)
        )
        for ((text, chord) in table) {
            assertEquals(text, chord, KeyChord.parse(text))
            assertEquals(text, text, KeyChord.parse(text)?.text())
        }
    }

    @Test
    fun rejectsEverythingElse() {
        val rejected = listOf(
            "", "Period", "Shift+Period", "Alt+Period", "Meta+Space", "Ctrl+Alt+Space", "Ctrl+Space",
            "Ctrl+", "Ctrl+Shift", "Ctrl+Nope", "Ctrl+Key1", "Ctrl+DigitA", "Shift+Ctrl+KeyE", "ctrl+Period"
        )
        for (text in rejected) assertNull(text, KeyChord.parse(text))
    }

    @Test
    fun theDefaultBindingsDoNotConflict() {
        assertEquals(emptyList<Pair<String, String>>(), KeyChord.conflicts(settings))
    }

    @Test
    fun twoActionsOnTheSameCombinationAreReported() {
        settings.setString("keybindings.toggle_full_width", "Ctrl+Period")
        assertEquals(
            listOf("keybindings.toggle_full_width" to "keybindings.toggle_punctuation"),
            KeyChord.conflicts(settings)
        )
    }

    @Test
    fun aConfigurableBindingCannotReuseAnEnabledFixedShortcut() {
        settings.setString("keybindings.toggle_punctuation", "Ctrl+Shift+KeyF")
        settings.setString("keybindings.toggle_full_width", "Ctrl+Shift+KeyR")
        assertEquals(
            listOf("keybindings.toggle_punctuation" to "keybindings.toggle_character_set_ctrl_shift_f"),
            KeyChord.conflicts(settings)
        )
        settings.setBool("keybindings.toggle_japanese_ctrl_shift_r", true)
        settings.setBool("keybindings.toggle_character_set_ctrl_shift_f", false)
        assertEquals(
            listOf("keybindings.toggle_full_width" to "keybindings.toggle_japanese_ctrl_shift_r"),
            KeyChord.conflicts(settings)
        )
    }

    @Test
    fun anEmptyBindingIsUnboundAndNeverConflicts() {
        settings.setString("keybindings.toggle_punctuation", "")
        settings.setString("keybindings.toggle_full_width", "")
        assertEquals(emptyList<Pair<String, String>>(), KeyChord.conflicts(settings))
    }

    @Test
    fun aProposedBindingIsJudgedBeforeItIsStored() {
        val found = KeyChord.conflicts(settings, "keybindings.toggle_full_width" to "Ctrl+Period")
        assertEquals(listOf("keybindings.toggle_full_width" to "keybindings.toggle_punctuation"), found)
        assertEquals(emptyList<Pair<String, String>>(), KeyChord.conflicts(settings))
    }

    @Test
    fun aShortcutIsShownAsTheKeysPrintedOnTheKeyboard() {
        assertEquals(listOf("Ctrl", "Shift", "E"), KeyChord.caps("Ctrl+Shift+KeyE"))
        assertEquals(listOf("Ctrl", "."), KeyChord.caps("Ctrl+Period"))
        assertEquals(listOf("Ctrl", "7"), KeyChord.caps("Ctrl+Digit7"))
        assertEquals(listOf("Ctrl", "Shift", "Space"), KeyChord.caps("Ctrl+Shift+Space"))
        assertEquals(emptyList<String>(), KeyChord.caps(""))
    }
}
