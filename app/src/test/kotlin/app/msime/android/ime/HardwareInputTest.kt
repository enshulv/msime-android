/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.service.application
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HardwareInputTest {
    private class Recorder : HardwareInput.Surface {
        override val engineReady = true
        override val panelOpen = false
        override val editorAttached = true
        var shows = true

        override fun ensureShown() = shows
        val calls = mutableListOf<String>()

        override fun strip(): CandidateView? = null
        override fun grid(): ExpandedCandidateView? = null
        override fun refresh() = Unit
        override fun closePanel() = Unit
        override fun toolbarAction(action: String) = Unit

        override fun languageChanged() {
            calls.add("language")
        }

        override fun notify(message: Int) {
            calls.add("$message")
        }
    }

    private object NoText : HardwareInput.Writer {
        override fun composed(text: String) = Unit

        override fun hardwarePunctuation(ascii: Char, literal: Boolean, highlight: Int) = Unit

        override fun literal(text: String) = Unit

        override fun finish(highlight: Int) = Unit

        override fun keyed() = Unit

        override fun chose(index: Int) = Unit
    }

    private val settings = SettingsStore(FakeContext())
    private val surface = Recorder()

    private val languages = LanguageState(settings)
    private val input = HardwareInput(
        { null },
        EditorGateway({ null }, { null }),
        languages,
        settings,
        NoText,
        surface
    )

    @Test
    fun theEnglishCandidateShortcutSwitchesBetweenChineseAndEnglish() {
        assertTrue(input.toggle(Shortcut.ENGLISH_CANDIDATES))
        assertEquals(MsimeEngine.MODE_ENGLISH, languages.mode)
        assertTrue(input.toggle(Shortcut.ENGLISH_CANDIDATES))
        assertEquals(MsimeEngine.MODE_CHINESE, languages.mode)
        assertEquals(
            listOf("language", "${R.string.mode_english}", "language", "${R.string.mode_chinese}"),
            surface.calls
        )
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
        assertEquals("${R.string.mode_japanese}", surface.calls.last())
    }
}
