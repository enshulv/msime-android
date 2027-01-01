/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class PreeditStyleTest {
    private val settings = SettingsStore(FakeContext())

    private fun shown(mode: Int = MsimeEngine.MODE_CHINESE) =
        PreeditStyle.read(settings).let { it.inline(mode, "nihao", "ni hao") to it.label(mode, "nihao", "ni hao") }

    @Test
    fun syllablesAreShownSeparatedByAnApostropheAndPickedWordsStayApart() {
        assertEquals("ni'hao'shi'j", separatedSyllables("ni hao shi j"))
        assertEquals("ni'hao", separatedSyllables("ni'hao"))
        assertEquals("ni'hao AB", separatedSyllables("ni hao AB"))
    }

    @Test
    fun theFieldAndTheBarGetTheSyllablesByDefault() {
        assertEquals("ni hao" to "ni hao", shown())
    }

    @Test
    fun eachPlaceHasItsOwnStyle() {
        settings.setString("appearance.field_preedit_style", "pinyin")
        assertEquals("ni hao" to "ni hao", shown())
        settings.setString("appearance.field_preedit_style", "empty")
        settings.setString("appearance.candidate_window_preedit_style", "empty")
        assertEquals("" to null, shown())
        settings.setString("appearance.field_preedit_style", "pinyin")
        assertEquals("ni hao" to null, shown())
        settings.setString("appearance.candidate_window_preedit_style", "raw")
        assertEquals("ni hao" to "nihao", shown())
    }

    @Test
    fun unknownValuesReadAsTheDefault() {
        settings.setString("appearance.field_preedit_style", "nope")
        settings.setString("appearance.candidate_window_preedit_style", "nope")
        assertEquals("ni hao" to "ni hao", shown())
    }

    @Test
    fun japaneseKeepsItsOwnDisplay() {
        settings.setString("appearance.field_preedit_style", "raw")
        settings.setString("appearance.candidate_window_preedit_style", "empty")
        assertEquals("ni hao" to "ni hao", shown(MsimeEngine.MODE_JAPANESE))
    }

    @Test
    fun aStyleSavedUnderTheOldKeyComesAlong() {
        for ((saved, inField) in listOf("pinyin" to "ni hao", "empty" to "", "raw" to "nihao")) {
            val context = FakeContext()
            val prefs = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)
            prefs.edit().putString("appearance.tsf_preedit_style", saved).apply()

            val style = PreeditStyle.read(SettingsStore(context))

            assertEquals(inField, style.inline(MsimeEngine.MODE_CHINESE, "nihao", "ni hao"))
            assertFalse(prefs.contains("appearance.tsf_preedit_style"))
        }
    }

    @Test
    fun keysThatSpellNothingReadableShowTheReadingWithoutSpaces() {
        for (keyboard in listOf(SettingsStore.KEYBOARD_9, SettingsStore.KEYBOARD_14, SettingsStore.KEYBOARD_18)) {
            settings.setKeyboardType(keyboard)
            assertEquals("nihao", typedKeys(settings, false, "64426", "ni hao"))
            assertEquals("ok fine", typedKeys(settings, true, "65", "ok fine"))
        }
    }

    @Test
    fun aGridReadingShowsOnlyTheSeparatorsTheUserTyped() {
        for (keyboard in listOf(SettingsStore.KEYBOARD_9, SettingsStore.KEYBOARD_14, SettingsStore.KEYBOARD_18)) {
            settings.setKeyboardType(keyboard)
            assertEquals("nihao", typedKeys(settings, false, "64426", "ni'hao"))
            assertEquals("ni'hao", typedKeys(settings, false, "64'426", "ni'hao"))
            assertEquals("ni'haonihao", typedKeys(settings, false, "64'42664426", "ni'hao'ni'hao"))
            assertEquals("ni'", typedKeys(settings, false, "64'", "ni'"))
            assertEquals("ni'hao'ni", typedKeys(settings, false, "64'426'64", "ni'hao'ni"))
        }
    }

    @Test
    fun theTypedKeysKeepTheCaseThePreeditShows() {
        assertEquals("nihaoR", typedKeys(settings, false, "nihaor", "ni haoR"))
        assertEquals("yes", typedKeys(settings, false, "yes", "ye s"))
        assertEquals("ni'hao", typedKeys(settings, false, "ni'hao", "ni hao"))
    }

    @Test
    fun anythingWithItsOwnDisplayKeepsIt() {
        assertEquals("か", typedKeys(settings, true, "rka", "か"))
        assertEquals(
            "iPhone" to "ni hao",
            PreeditStyle.read(settings).let {
                it.inline(MsimeEngine.MODE_ENGLISH, "iphone", "iPhone") to
                    it.label(MsimeEngine.MODE_ENGLISH, "nihao", "ni hao")
            }
        )
    }
}
