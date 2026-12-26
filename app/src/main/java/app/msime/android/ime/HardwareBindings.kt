/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.settings.KeyChord
import app.msime.android.settings.PunctuationLock
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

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
                arrows = settings.getBool(
                    SettingKeys.GeneralCandidateArrowNavigation.STORAGE,
                    SettingKeys.GeneralCandidateArrowNavigation.DEFAULT
                ),
                shiftSwitches = settings.getBool(
                    SettingKeys.KeybindingsSwitchLanguageShift.STORAGE,
                    SettingKeys.KeybindingsSwitchLanguageShift.DEFAULT
                ),
                ctrlSwitches = settings.getBool(
                    SettingKeys.KeybindingsSwitchLanguageCtrl.STORAGE,
                    SettingKeys.KeybindingsSwitchLanguageCtrl.DEFAULT
                ),
                ctrlAltSpaceSwitches = settings.getBool(
                    SettingKeys.KeybindingsSwitchLanguageCtrlAltSpace.STORAGE,
                    SettingKeys.KeybindingsSwitchLanguageCtrlAltSpace.DEFAULT
                ),
                chords = chords(settings),
                quanpinOnShiftEnter = settings.getBool(
                    SettingKeys.KeybindingsCommitPinyinShiftEnter.STORAGE,
                    SettingKeys.KeybindingsCommitPinyinShiftEnter.DEFAULT
                ),
                wordKeys = wordKeys(settings),
                semicolonQuoteSelect = settings.getBool(
                    SettingKeys.InputSecondThirdSemicolonQuote.STORAGE,
                    SettingKeys.InputSecondThirdSemicolonQuote.DEFAULT
                ),
                shiftSelects = settings.getBool(
                    SettingKeys.InputSecondThirdShift.STORAGE,
                    SettingKeys.InputSecondThirdShift.DEFAULT
                ),
                ctrlSelects = settings.getBool(
                    SettingKeys.InputSecondThirdCtrl.STORAGE,
                    SettingKeys.InputSecondThirdCtrl.DEFAULT
                ),
                quoteSelectsThird = settings.getBool(
                    SettingKeys.InputQuanpinQuoteSelectsThird.STORAGE,
                    SettingKeys.InputQuanpinQuoteSelectsThird.DEFAULT
                ),
                punctuationFollows = follows,
                vimApps = settings.getString(SettingKeys.InputVimModeApps.STORAGE, "").orEmpty()
                    .split(SettingKeys.InputVimModeApps.SEPARATOR)
                    .filter { it.isNotEmpty() }
                    .toSet()
            )
        }

        private fun paging(settings: SettingsStore): Set<PagingGroup> = PagingGroup.entries.filter {
            when (it) {
                PagingGroup.MINUS_EQUAL -> settings.getBool(
                    SettingKeys.GeneralPagingMinusEqual.STORAGE,
                    SettingKeys.GeneralPagingMinusEqual.DEFAULT
                )

                PagingGroup.COMMA_PERIOD -> settings.getBool(
                    SettingKeys.GeneralPagingCommaPeriod.STORAGE,
                    SettingKeys.GeneralPagingCommaPeriod.DEFAULT
                )

                PagingGroup.BRACKETS -> settings.getBool(
                    SettingKeys.GeneralPagingBrackets.STORAGE,
                    SettingKeys.GeneralPagingBrackets.DEFAULT
                )

                PagingGroup.TAB -> settings.getBool(
                    SettingKeys.GeneralPagingTab.STORAGE,
                    SettingKeys.GeneralPagingTab.DEFAULT
                )

                PagingGroup.PAGE -> settings.getBool(
                    SettingKeys.GeneralPagingPageUpDown.STORAGE,
                    SettingKeys.GeneralPagingPageUpDown.DEFAULT
                )
            }
        }.toSet()

        private fun chords(settings: SettingsStore): Map<KeyChord, Shortcut> {
            val chords = mutableMapOf<KeyChord, Shortcut>()
            fun bind(key: String, def: String, shortcut: Shortcut) {
                KeyChord.parse(settings.getString(key, def).orEmpty())?.let { chords[it] = shortcut }
            }
            bind(
                SettingKeys.KeybindingsToggleEnglishCandidates.STORAGE,
                SettingKeys.KeybindingsToggleEnglishCandidates.DEFAULT,
                Shortcut.ENGLISH_CANDIDATES
            )
            bind(
                SettingKeys.KeybindingsToggleFullWidth.STORAGE,
                SettingKeys.KeybindingsToggleFullWidth.DEFAULT,
                Shortcut.FULL_WIDTH
            )
            bind(
                SettingKeys.KeybindingsTogglePunctuation.STORAGE,
                SettingKeys.KeybindingsTogglePunctuation.DEFAULT,
                Shortcut.PUNCTUATION
            )
            if (settings.getBool(
                    SettingKeys.KeybindingsToggleCharacterSetCtrlShiftF.STORAGE,
                    SettingKeys.KeybindingsToggleCharacterSetCtrlShiftF.DEFAULT
                )
            ) {
                chords[KeyChord.characterSet()] = Shortcut.CHARACTER_SET
            }
            if (settings.getBool(
                    SettingKeys.KeybindingsToggleJapaneseCtrlShiftR.STORAGE,
                    SettingKeys.KeybindingsToggleJapaneseCtrlShiftR.DEFAULT
                )
            ) {
                chords[KeyChord.japanese()] = Shortcut.JAPANESE
            }
            return chords
        }

        private fun wordKeys(settings: SettingsStore): WordKeys? {
            val enabled = settings.getBool(
                SettingKeys.InputWordToCharacter.STORAGE,
                SettingKeys.InputWordToCharacter.DEFAULT
            )
            if (!enabled) return null
            val keys = SettingKeys.InputWordToCharacterKeys.read(
                settings.getString(
                    SettingKeys.InputWordToCharacterKeys.STORAGE,
                    SettingKeys.InputWordToCharacterKeys.DEFAULT
                )
            )
            return if (keys == "minus_equal") WordKeys.MINUS_EQUAL else WordKeys.BRACKETS
        }
    }
}
