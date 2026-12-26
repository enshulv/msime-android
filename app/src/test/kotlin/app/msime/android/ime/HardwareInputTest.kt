/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.service.application
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HardwareInputTest {
    private class Recorder : HardwareInput.Surface {
        override val engineReady = true
        override val panelOpen = false
        override val editorAttached = true
        val calls = mutableListOf<String>()

        override fun ensureShown() = true
        override fun strip(): CandidateView? = null
        override fun grid(): ExpandedCandidateView? = null
        override fun refresh() = Unit
        override fun closePanel() = Unit
        override fun toolbarAction(action: String) = Unit

        override fun leaveComposition() {
            calls.add("leave")
        }

        override fun languageChanged() {
            calls.add("language")
        }

        override fun notify(text: String) {
            calls.add(text)
        }
    }

    private val settings = SettingsStore(application)
    private val surface = Recorder()
    private val languages = LanguageState(settings)
    private val input = HardwareInput(
        { null },
        EditorGateway({ null }, { null }),
        languages,
        settings,
        ServiceRecords(application, settings, PrivacyGate()),
        surface
    )

    @Test
    fun theEnglishCandidateShortcutSwitchesBetweenChineseAndEnglish() {
        assertTrue(input.toggle(Shortcut.ENGLISH_CANDIDATES))
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.mode)
        assertTrue(input.toggle(Shortcut.ENGLISH_CANDIDATES))
        assertEquals(MsimeEngine.MODE_CHINESE, languages.mode)
        assertEquals(listOf("leave", "language", "英文输入", "leave", "language", "中文输入"), surface.calls)
    }

    @Test
    fun theEnglishCandidateShortcutIsLeftAloneInJapaneseMode() {
        languages.toggleJapanese()
        assertFalse(input.toggle(Shortcut.ENGLISH_CANDIDATES))
        assertEquals(MsimeEngine.MODE_JAPANESE, languages.mode)
        assertEquals(emptyList<String>(), surface.calls)
    }

    @Test
    fun theEnglishCandidateShortcutNamesTheLanguageItReturnsTo() {
        settings.setBool(SettingKeys.InputMode.STORAGE, true)
        languages.toggleEnglishCandidates()
        surface.calls.clear()
        assertTrue(input.toggle(Shortcut.ENGLISH_CANDIDATES))
        assertEquals("日语输入", surface.calls.last())
    }
}
