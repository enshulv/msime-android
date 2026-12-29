/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.upgrade

import android.content.Context
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read
import app.msime.android.testing.FakeContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private val OPENED = listOf(
    SettingKeys.InputSmartPunctuationDirectDigit,
    SettingKeys.InputSmartPunctuationRepeatToChinese,
    SettingKeys.GeneralEmojiMixedInput,
    SettingKeys.QuanpinAutocorrectInsertion,
    SettingKeys.InputWubiMixedPinyin,
    SettingKeys.InputWubiCodeHint,
    SettingKeys.AndroidHandwritingEnabled
)

@RunWith(RobolectricTestRunner::class)
class FeelDefaultsTest {
    private val old = LegacyFixture()
    private val context = FakeContext()

    @After
    fun tearDown() = old.delete()

    private fun saved() = context.getSharedPreferences("msime_settings", Context.MODE_PRIVATE)

    @Test
    fun aFreshInstallHasTheSwitchesOnWithoutWritingThem() {
        val store = SettingsStore(context)

        assertEquals(OPENED.map { true }, OPENED.map { store.read(it) })
        assertEquals(false, store.read(SettingKeys.VoiceInputVoiceInput))
        assertEquals(emptyList<String>(), OPENED.map { it.storage }.filter(saved()::contains))
    }

    @Test
    fun aSwitchSavedOffStaysOff() {
        val edit = saved().edit()
        OPENED.forEach { edit.putBoolean(it.storage, false) }
        edit.apply()

        val store = SettingsStore(context)

        assertEquals(OPENED.map { false }, OPENED.map { store.read(it) })
    }

    @Test
    fun anUpgradeKeepsWhatTheReleasedAppHadOff() {
        old.preferences(
            """{"smart_punctuation_repeat":false,"smart_punctuation_direct_digit":false,
                "voice_input":{"enabled":false},"wubi_code_hint":false,"wubi_mixed_pinyin":false,
                "quanpin":{"autocorrect_extra":false}}"""
        )

        old.upgrade().importSettings()

        val settings = old.settings.all
        assertEquals(false, settings[SettingKeys.InputSmartPunctuationDirectDigit.storage])
        assertEquals(false, settings[SettingKeys.InputSmartPunctuationRepeatToChinese.STORAGE])
        assertEquals(false, settings[SettingKeys.VoiceInputVoiceInput.STORAGE])
        assertEquals(false, settings[SettingKeys.GeneralEmojiMixedInput.STORAGE])
        assertEquals(false, settings[SettingKeys.QuanpinAutocorrectInsertion.STORAGE])
        assertEquals(false, settings[SettingKeys.InputWubiMixedPinyin.STORAGE])
        assertEquals(false, settings[SettingKeys.InputWubiCodeHint.STORAGE])
    }
}
