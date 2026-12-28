/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.engine.activeMode
import app.msime.android.keyboard.KeyAction
import app.msime.android.settings.ChineseScheme
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LanguageSwitchServiceTest {
    private fun ServiceHarness.switchWhileComposing() {
        assertTrue(engine.composing())
        press(KeyAction.Language)
        assertFalse(engine.composing())
    }

    private fun choose(key: String, value: Int) {
        settingsPreferences().edit().putInt(key, value).commit()
    }

    @Test
    fun switchingLanguageShowsNoPopUpOverTheKeys() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Language)
        assertNull(ShadowToast.getLatestToast())
    }

    @Test
    fun switchingLanguageLeavesTheTypedPinyinLettersInTheField() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.switchWhileComposing()
        keyboard.type("a")
        assertEquals("nihaoa", keyboard.screen)
    }

    @Test
    fun switchingLanguageLeavesTheTypedEnglishLettersInTheField() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Language)
        keyboard.type("ok")
        keyboard.switchWhileComposing()
        keyboard.type("a")
        assertEquals("oka", keyboard.screen)
    }

    @Test
    fun switchingLanguageOnNineKeysCommitsNothing() {
        choose("keyboard_type", SettingsStore.KEYBOARD_9)
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Digit('6'))
        keyboard.switchWhileComposing()
        assertEquals(emptyList<String>(), keyboard.committed)
    }

    @Test
    fun switchingLanguageInZhuyinCommitsNothing() {
        choose("chinese_scheme", ChineseScheme.ZHUYIN.stored)
        val keyboard = ServiceHarness()
        "su3".forEach { keyboard.press(KeyAction.Zhuyin(it)) }
        keyboard.switchWhileComposing()
        assertEquals(emptyList<String>(), keyboard.committed)
    }

    @Test
    fun switchingLanguageInJapaneseCommitsNothing() {
        settingsPreferences().edit().putBoolean(SettingKeys.InputMode.STORAGE, true).commit()
        val keyboard = ServiceHarness()
        keyboard.type("ka")
        keyboard.switchWhileComposing()
        assertEquals(emptyList<String>(), keyboard.committed)
    }

    @Test
    fun switchingLanguageInAQuickModeCommitsNothing() {
        val keyboard = ServiceHarness()
        keyboard.type("v1")
        assertEquals('V', keyboard.engine.activeMode())
        keyboard.switchWhileComposing()
        assertEquals(emptyList<String>(), keyboard.committed)
    }
}
