/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.services.translation.translationPreferences
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read

fun notesUnderCandidates(settings: SettingsStore): Boolean {
    val translation = settings.translationPreferences()
    if (translation.chineseOn || translation.englishOn || settings.showCandidateComment()) return true
    return when (KeyboardOption.chosen(settings)) {
        KeyboardOption.FULL ->
            settings.read(SettingKeys.HelpcodeQuanpinHelpcode) &&
                settings.read(SettingKeys.HelpcodeShowQpHelpcodeInCandidateWindow)

        KeyboardOption.SHUANGPIN ->
            settings.read(SettingKeys.HelpcodeShowSpHelpcodeInCandidateWindow) && shuangpinHelping(settings)

        KeyboardOption.WUBI -> settings.read(SettingKeys.InputWubiCodeHint)

        else -> false
    }
}

private fun shuangpinHelping(settings: SettingsStore): Boolean = listOf(
    SettingKeys.HelpcodeShuangpinHelpcode,
    SettingKeys.HelpcodeShuangpinDirectHelpcode,
    SettingKeys.HelpcodeShuangpinMidSentenceHelpcode
).any(settings::read)
