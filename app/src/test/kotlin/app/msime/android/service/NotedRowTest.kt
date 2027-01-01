/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import app.msime.android.R
import app.msime.android.ime.KeyboardOption
import app.msime.android.ime.notesUnderCandidates
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class NotedRowTest {
    private val settings = SettingsStore(RuntimeEnvironment.getApplication())

    private fun turn(storage: String, on: Boolean) = settings.raw().edit().putBoolean(storage, on).commit()

    private fun row(harness: ServiceHarness) = harness.rootView.findViewById<View>(R.id.top_strip).layoutParams.height

    @Test
    fun theRowGrowsWhileTranslationIsOnAndShrinksBack() {
        assertEquals(52, row(ServiceHarness()))

        turn(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
        val harness = ServiceHarness()
        assertEquals(60, row(harness))

        turn(SettingKeys.GeneralCandidateTranslations.STORAGE, false)
        harness.service.onStartInputView(harness.service.currentInputEditorInfo, false)
        assertEquals(52, row(harness))
    }

    @Test
    fun theHeightStaysWhileTyping() {
        turn(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
        val harness = ServiceHarness()
        harness.type("nihao")
        assertEquals(60, row(harness))
    }

    @Test
    fun everySourceOfNotesCountsOnItsOwn() {
        assertFalse(notesUnderCandidates(settings))
        val sources = listOf(
            SettingKeys.GeneralEnglishCandidateTranslations.STORAGE,
            SettingKeys.AndroidShowCandidateComment.STORAGE
        )
        for (source in sources) {
            turn(source, true)
            assertTrue(source, notesUnderCandidates(settings))
            turn(source, false)
            assertFalse(source, notesUnderCandidates(settings))
        }
    }

    @Test
    fun aKeyboardCountsOnlyItsOwnNotes() {
        turn(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, false)
        turn(SettingKeys.InputWubiCodeHint.STORAGE, true)
        turn(SettingKeys.HelpcodeShuangpinHelpcode.STORAGE, true)
        turn(SettingKeys.HelpcodeShowSpHelpcodeInCandidateWindow.STORAGE, true)
        assertFalse(notesUnderCandidates(settings))

        settings.setKeyboardType(KeyboardOption.SHUANGPIN.type)
        settings.setChineseScheme(ChineseScheme.SHUANGPIN.stored)
        assertTrue(notesUnderCandidates(settings))
        turn(SettingKeys.HelpcodeShuangpinHelpcode.STORAGE, false)
        assertFalse(notesUnderCandidates(settings))

        settings.setKeyboardType(KeyboardOption.WUBI.type)
        settings.setChineseScheme(ChineseScheme.WUBI.stored)
        assertTrue(notesUnderCandidates(settings))
        turn(SettingKeys.InputWubiCodeHint.STORAGE, false)
        assertFalse(notesUnderCandidates(settings))
    }

    @Test
    fun helpcodesCountOnlyWhenTheyAreOnAndShown() {
        turn(SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow.STORAGE, true)
        turn(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, false)
        assertFalse(notesUnderCandidates(settings))

        turn(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, true)
        assertTrue(notesUnderCandidates(settings))

        turn(SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow.STORAGE, false)
        assertFalse(notesUnderCandidates(settings))
    }
}
