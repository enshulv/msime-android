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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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
    fun switchingLanguageCommitsTheTypedPinyinLetters() {
        val keyboard = ServiceHarness()
        keyboard.type("nihao")
        keyboard.switchWhileComposing()
        assertEquals(listOf("nihao"), keyboard.committed)
    }

    @Test
    fun switchingLanguageCommitsTheTypedEnglishLetters() {
        val keyboard = ServiceHarness()
        keyboard.press(KeyAction.Language)
        keyboard.type("ok")
        keyboard.switchWhileComposing()
        assertEquals(listOf("ok"), keyboard.committed)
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
