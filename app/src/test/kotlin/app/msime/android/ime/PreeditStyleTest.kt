/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

class PreeditStyleTest {
    private val settings = SettingsStore(FakeContext())

    private fun shown(mode: Int = MsimeEngine.MODE_CHINESE) =
        PreeditStyle.read(settings).let { it.inline(mode, "nihao", "ni hao") to it.label(mode, "ni hao") }

    @Test
    fun pinyinIsTheDefaultForBothPlaces() {
        assertEquals("ni hao" to "ni hao", shown())
    }

    @Test
    fun eachPlaceHasItsOwnStyle() {
        settings.setString("appearance.tsf_preedit_style", "raw")
        assertEquals("nihao" to "ni hao", shown())
        settings.setString("appearance.tsf_preedit_style", "empty")
        settings.setString("appearance.candidate_window_preedit_style", "empty")
        assertEquals("" to null, shown())
        settings.setString("appearance.tsf_preedit_style", "pinyin")
        assertEquals("ni hao" to null, shown())
    }

    @Test
    fun unknownValuesReadAsTheDefault() {
        settings.setString("appearance.tsf_preedit_style", "nope")
        settings.setString("appearance.candidate_window_preedit_style", "raw")
        assertEquals("ni hao" to "ni hao", shown())
    }

    @Test
    fun japaneseKeepsItsOwnDisplay() {
        settings.setString("appearance.tsf_preedit_style", "raw")
        settings.setString("appearance.candidate_window_preedit_style", "empty")
        assertEquals("ni hao" to "ni hao", shown(MsimeEngine.MODE_JAPANESE))
    }
}
