/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.engine.PagingGroup
import app.msime.android.settings.KeyChord
import app.msime.android.settings.PunctuationLock
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.StringSetting
import app.msime.android.settings.read

enum class WordKeys(val first: Char, val last: Char, val group: PagingGroup) {
    BRACKETS('[', ']', PagingGroup.BRACKETS),
    MINUS_EQUAL('-', '=', PagingGroup.MINUS_EQUAL)
}

data class HardwareBindings(
    val paging: Set<PagingGroup>,
    val arrows: Boolean,
    val shiftSwitches: Boolean,
    val ctrlSwitches: Boolean,
    val ctrlAltSpaceSwitches: Boolean,
    val chords: Map<KeyChord, Shortcut>,
    val quanpinOnShiftEnter: Boolean,
    val wordKeys: WordKeys?,
    val semicolonQuoteSelect: Boolean,
    val shiftSelects: Boolean,
    val ctrlSelects: Boolean,
    val quoteSelectsThird: Boolean,
    val punctuationFollows: Boolean,
    val vimApps: Set<String>
) {
    companion object {
        fun read(settings: SettingsStore): HardwareBindings {
            val follows = PunctuationLock.of(settings) == PunctuationLock.FOLLOW
            return HardwareBindings(
                paging = paging(settings),
                arrows = settings.read(SettingKeys.GeneralCandidateArrowNavigation),
                shiftSwitches = settings.read(SettingKeys.KeybindingsSwitchLanguageShift),
                ctrlSwitches = settings.read(SettingKeys.KeybindingsSwitchLanguageCtrl),
                ctrlAltSpaceSwitches = settings.read(SettingKeys.KeybindingsSwitchLanguageCtrlAltSpace),
                chords = chords(settings),
                quanpinOnShiftEnter = settings.read(SettingKeys.KeybindingsCommitPinyinShiftEnter),
                wordKeys = wordKeys(settings),
                semicolonQuoteSelect = settings.read(SettingKeys.InputSecondThirdSemicolonQuote),
                shiftSelects = settings.read(SettingKeys.InputSecondThirdShift),
                ctrlSelects = settings.read(SettingKeys.InputSecondThirdCtrl),
                quoteSelectsThird = settings.read(SettingKeys.InputQuanpinQuoteSelectsThird),
                punctuationFollows = follows,
                vimApps = settings.getString(SettingKeys.InputVimModeApps.STORAGE, "").orEmpty()
                    .split(SettingKeys.InputVimModeApps.SEPARATOR)
                    .filter { it.isNotEmpty() }
                    .toSet()
            )
        }

        private fun paging(settings: SettingsStore): Set<PagingGroup> = PagingGroup.entries.filter {
            when (it) {
                PagingGroup.MINUS_EQUAL -> settings.read(SettingKeys.GeneralPagingMinusEqual)
                PagingGroup.COMMA_PERIOD -> settings.read(SettingKeys.GeneralPagingCommaPeriod)
                PagingGroup.BRACKETS -> settings.read(SettingKeys.GeneralPagingBrackets)
                PagingGroup.TAB -> settings.read(SettingKeys.GeneralPagingTab)
                PagingGroup.PAGE -> settings.read(SettingKeys.GeneralPagingPageUpDown)
            }
        }.toSet()

        private fun chords(settings: SettingsStore): Map<KeyChord, Shortcut> {
            val chords = mutableMapOf<KeyChord, Shortcut>()
            fun bind(setting: StringSetting, shortcut: Shortcut) {
                KeyChord.parse(settings.read(setting).orEmpty())?.let { chords[it] = shortcut }
            }
            bind(
                SettingKeys.KeybindingsToggleEnglishCandidates,
                Shortcut.ENGLISH_CANDIDATES
            )
            bind(
                SettingKeys.KeybindingsToggleFullWidth,
                Shortcut.FULL_WIDTH
            )
            bind(
                SettingKeys.KeybindingsTogglePunctuation,
                Shortcut.PUNCTUATION
            )
            if (settings.read(SettingKeys.KeybindingsToggleCharacterSetCtrlShiftF)) {
                chords[KeyChord.characterSet()] = Shortcut.CHARACTER_SET
            }
            if (settings.read(SettingKeys.KeybindingsToggleJapaneseCtrlShiftR)) {
                chords[KeyChord.japanese()] = Shortcut.JAPANESE
            }
            return chords
        }

        private fun wordKeys(settings: SettingsStore): WordKeys? {
            val enabled = settings.read(SettingKeys.InputWordToCharacter)
            if (!enabled) return null
            val keys = SettingKeys.InputWordToCharacterKeys.read(
                settings.read(SettingKeys.InputWordToCharacterKeys)
            )
            return if (keys == "minus_equal") WordKeys.MINUS_EQUAL else WordKeys.BRACKETS
        }
    }
}
