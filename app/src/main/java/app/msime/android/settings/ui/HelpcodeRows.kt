package app.msime.android.settings.ui

import app.msime.android.R
import app.msime.android.settings.SettingKeys

internal object HelpcodeRows {
    private val tail = SettingKeys.HelpcodeShuangpinHelpcode.KEY
    private val attached = SettingKeys.HelpcodeShuangpinHelpcodeDirect.KEY
    private val mid = SettingKeys.HelpcodeShuangpinMidSentenceHelpcode.KEY
    private val direct = SettingKeys.HelpcodeShuangpinDirectHelpcode.KEY

    val shuangpin = listOf(
        ModeRow(
            R.string.helpcode_row_tail,
            listOf(
                ModeRow.Mode(R.string.helpcode_mode_off, null, tail to false),
                ModeRow.Mode(
                    R.string.helpcode_mode_led,
                    R.string.helpcode_tail_led_hint,
                    tail to true,
                    attached to false
                ),
                ModeRow.Mode(
                    R.string.helpcode_mode_attached,
                    R.string.helpcode_tail_attached_hint,
                    tail to true,
                    attached to true
                )
            ),
            overriddenBy = direct,
            overriddenRes = R.string.helpcode_tail_overridden_hint
        ),
        ChipRow(
            R.string.helpcode_row_tail_keys,
            mapOf(
                SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon.KEY to R.string.helpcode_key_semicolon,
                SettingKeys.HelpcodeShuangpinHelpcodeTriggerBacktick.KEY to R.string.helpcode_key_backtick,
                SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.KEY to R.string.helpcode_key_uppercase
            )
        ),
        ModeRow(
            R.string.helpcode_row_mid,
            listOf(
                ModeRow.Mode(R.string.helpcode_mode_off, null, mid to false, direct to false),
                ModeRow.Mode(R.string.helpcode_mode_led, R.string.helpcode_mid_led_hint, mid to true, direct to false),
                ModeRow.Mode(R.string.helpcode_mode_attached, R.string.helpcode_mid_attached_hint, direct to true)
            )
        ),
        ChipRow(
            R.string.helpcode_row_mid_keys,
            mapOf(
                SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeBacktick.KEY to R.string.helpcode_key_backtick,
                SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeSemicolon.KEY to R.string.helpcode_key_semicolon,
                SettingKeys.HelpcodeShuangpinMidSentenceHelpcodeUppercase.KEY to R.string.helpcode_key_uppercase
            )
        ),
        ChipRow(
            R.string.helpcode_row_ending,
            mapOf(
                SettingKeys.HelpcodeShuangpinDirectHelpcodeSlash.KEY to R.string.helpcode_key_slash,
                SettingKeys.HelpcodeShuangpinDirectHelpcodeUppercase.KEY to R.string.helpcode_key_second_uppercase
            )
        )
    )

    val paging = ChipRow(
        R.string.helpcode_row_paging,
        mapOf(
            SettingKeys.HelpcodePagingHelpcodeMinusEqual.KEY to R.string.keys_minus_equal,
            SettingKeys.HelpcodePagingHelpcodeCommaPeriod.KEY to R.string.keys_comma_period,
            SettingKeys.HelpcodePagingHelpcodeBrackets.KEY to R.string.keys_brackets,
            SettingKeys.HelpcodePagingHelpcodeTab.KEY to R.string.keys_tab,
            SettingKeys.HelpcodePagingHelpcodePageUpDown.KEY to R.string.keys_page_up_down
        ),
        R.string.helpcode_paging_blocked
    )
}
