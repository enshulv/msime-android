package app.msime.android.settings.ui

import app.msime.android.R
import app.msime.android.settings.SettingKeys

internal object HardwareRows {
    val keys = listOf(
        ChipRow(
            R.string.shortcut_row_language,
            mapOf(
                SettingKeys.KeybindingsSwitchLanguageShift.KEY to R.string.keys_shift,
                SettingKeys.KeybindingsSwitchLanguageCtrl.KEY to R.string.keys_ctrl,
                SettingKeys.KeybindingsSwitchLanguageCtrlAltSpace.KEY to R.string.keys_ctrl_alt_space
            )
        ),
        ChipRow(
            R.string.shortcut_row_voice,
            mapOf(
                SettingKeys.VoiceInputHotkeyRalt.KEY to R.string.keys_right_alt,
                SettingKeys.VoiceInputHotkeyCtrlF9.KEY to R.string.keys_ctrl_f9,
                SettingKeys.VoiceInputHotkeyCtrlWin.KEY to R.string.keys_ctrl_meta,
                SettingKeys.VoiceInputHotkeyRctrlRalt.KEY to R.string.keys_right_ctrl_right_alt
            )
        )
    )

    val selection = listOf(
        ChipRow(
            R.string.shortcut_row_paging,
            mapOf(
                SettingKeys.GeneralPagingMinusEqual.KEY to R.string.keys_minus_equal,
                SettingKeys.GeneralPagingCommaPeriod.KEY to R.string.keys_comma_period,
                SettingKeys.GeneralPagingBrackets.KEY to R.string.keys_brackets,
                SettingKeys.GeneralPagingTab.KEY to R.string.keys_tab,
                SettingKeys.GeneralPagingPageUpDown.KEY to R.string.keys_page_up_down
            )
        ),
        ChipRow(
            R.string.shortcut_row_second_third,
            mapOf(
                SettingKeys.InputSecondThirdSemicolonQuote.KEY to R.string.keys_semicolon_quote,
                SettingKeys.InputSecondThirdShift.KEY to R.string.keys_both_shift,
                SettingKeys.InputSecondThirdCtrl.KEY to R.string.keys_both_ctrl
            )
        )
    )

    val marks = ChipRow(
        R.string.input_row_enumeration_comma,
        mapOf(
            SettingKeys.InputEnumerationCommaBackslash.KEY to R.string.keys_backslash,
            SettingKeys.InputEnumerationCommaSlash.KEY to R.string.keys_slash
        )
    )
}
