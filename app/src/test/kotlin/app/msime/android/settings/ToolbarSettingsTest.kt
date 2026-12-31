/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ToolbarSettingsTest {
    private val context = FakeContext()
    private val settings = ToolbarSettings(SettingsStore(context))
    private val values get() = context.preferences("msime_settings").values

    @Test
    fun nothingStoredKeepsTheShippedKeyboard() {
        assertEquals(100, settings.candidateBarHeightPercent())
        assertEquals("off", settings.oneHanded())
        assertEquals(listOf("settings", "translate", "skin", "clipboard"), settings.toolbarItems())
        assertEquals(emptyMap<String, String>(), settings.pinyinSwipeSymbols())
    }

    @Test
    fun valuesSurviveARoundTrip() {
        settings.setCandidateBarHeightPercent(150)
        settings.setOneHanded("left")
        settings.setToolbarItems(listOf("emoji", "hide"))
        settings.setPinyinSwipeSymbols(mapOf("a" to ";", "q" to ""))
        val reread = ToolbarSettings(SettingsStore(context))
        assertEquals(150, reread.candidateBarHeightPercent())
        assertEquals("left", reread.oneHanded())
        assertEquals(listOf("emoji", "hide"), reread.toolbarItems())
        assertEquals(mapOf("a" to ";", "q" to ""), reread.pinyinSwipeSymbols())
    }

    @Test
    fun anEmptyToolbarStaysEmpty() {
        settings.setToolbarItems(emptyList())
        assertEquals(emptyList<String>(), settings.toolbarItems())
    }

    @Test
    fun damagedValuesFallBackWithoutCrashing() {
        values[SettingKeys.AndroidToolbarItems.STORAGE] = 7
        values["android.candidate_bar_height"] = "tall"
        values["android.one_handed"] = true
        values["android.pinyin_swipe_symbols"] = "not json"
        assertEquals(listOf("settings", "translate", "skin", "clipboard"), settings.toolbarItems())
        assertEquals(100, settings.candidateBarHeightPercent())
        assertEquals("off", settings.oneHanded())
        assertEquals(emptyMap<String, String>(), settings.pinyinSwipeSymbols())
    }

    @Test
    fun outOfRangeValuesAreClampedOrIgnored() {
        values["android.candidate_bar_height"] = 900
        values["android.one_handed"] = "middle"
        assertEquals(200, settings.candidateBarHeightPercent())
        assertEquals("off", settings.oneHanded())
    }

    @Test
    fun badSwipeEntriesAreSkippedOneByOne() {
        values["android.pinyin_swipe_symbols"] = """{"a":";","b":"——","C":"x","1":"x","d":3,"e":"😀"}"""
        assertEquals(mapOf("a" to ";", "e" to "😀"), settings.pinyinSwipeSymbols())
    }
}
