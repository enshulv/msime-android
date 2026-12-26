/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.ui.SettingsSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MixedSettingsServiceTest {
    private fun store(change: android.content.SharedPreferences.Editor.() -> Unit) {
        settingsPreferences().edit().apply(change).commit()
    }

    private fun ServiceHarness.comeBack() {
        val info = EditorInfo().also { it.inputType = InputType.TYPE_CLASS_TEXT }
        service.onFinishInputView(false)
        service.onStartInputView(info, false)
    }

    private fun ServiceHarness.candidatesFor(keys: String): List<MsimeEngine.Candidate> {
        engine.clear()
        type(keys)
        return engine.candidates()
    }

    private fun ServiceHarness.englishOnTheFirstPage() =
        candidatesFor("women").take(FIRST_PAGE).count { it.source == "english" }

    @Test
    fun theMixingSwitchTakesEffectWhenTheKeyboardComesBack() {
        store { putBoolean(SettingKeys.GeneralEmojiMixedInput.STORAGE, true) }
        val keyboard = ServiceHarness()
        assertTrue(keyboard.candidatesFor("nihao").any { it.source == "emoji" })

        store { putBoolean(SettingKeys.UtilityMixedCandidates.STORAGE, false) }
        keyboard.comeBack()

        assertEquals(0, keyboard.engine.getOptionByKey(SettingKeys.UtilityMixedCandidates.KEY))
        assertFalse(keyboard.candidatesFor("nihao").any { it.source == "emoji" })
    }

    @Test
    fun theShortestMixedEnglishWordFollowsTheSetting() {
        val keyboard = ServiceHarness()
        assertTrue(keyboard.candidatesFor("time").any { it.text == "time" })
        assertFalse(keyboard.candidatesFor("time").any { it.text == "times" })

        store { putInt(SettingKeys.GeneralCnEnMixedInputMinChars.STORAGE, 4) }
        keyboard.comeBack()

        assertEquals(4, keyboard.engine.getOptionByKey(SettingKeys.GeneralCnEnMixedInputMinChars.KEY))
        assertTrue(keyboard.candidatesFor("time").any { it.text == "times" })
    }

    @Test
    fun theNumberOfEnglishWordsOnTheFirstPageFollowsTheSetting() {
        val keyboard = ServiceHarness()
        assertEquals(1, keyboard.englishOnTheFirstPage())

        store { putInt(SettingKeys.GeneralCnEnMixedInputFirstPageCount.STORAGE, 3) }
        keyboard.comeBack()

        assertEquals(3, keyboard.engine.getOptionByKey(SettingKeys.GeneralCnEnMixedInputFirstPageCount.KEY))
        assertTrue(keyboard.englishOnTheFirstPage() > 1)
    }

    @Test
    fun aStoredDateMenuSwitchStaysOffAndOutOfTheSettings() {
        store { putBoolean(SettingKeys.UtilityDateTimeMenu.STORAGE, true) }
        val keyboard = ServiceHarness()

        assertEquals(0, keyboard.engine.getOptionByKey(SettingKeys.UtilityDateTimeMenu.KEY))
        assertFalse(keyboard.candidatesFor("riqi").any { it.source == "datemenu" })
        assertFalse(SettingsSearch.settings().any { it.anchor == SettingKeys.UtilityDateTimeMenu.KEY })
    }

    private companion object {
        const val FIRST_PAGE = 6
    }
}
