package app.msime.android.settings

import android.content.SharedPreferences

private val MIGRATED_KEYS = listOf(
    SettingKeys.HelpcodeQuanpinHelpcode.STORAGE,
    SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcode.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcodeDirect.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.STORAGE
)

fun migrateHelpcodeSettings(prefs: SharedPreferences) {
    val old = SettingKeys.AndroidHelpcodeScheme
    val chosen = prefs.getInt(old.STORAGE, old.DEFAULT)
    if (chosen <= old.DEFAULT || MIGRATED_KEYS.any(prefs::contains)) return
    val scheme = old.VALUES.getOrNull(chosen) ?: return
    prefs.edit()
        .putBoolean(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, true)
        .putString(SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE, scheme)
        .putBoolean(SettingKeys.HelpcodeShuangpinHelpcode.STORAGE, true)
        .putString(SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE, scheme)
        .putBoolean(SettingKeys.HelpcodeShuangpinHelpcodeDirect.STORAGE, false)
        .putBoolean(SettingKeys.HelpcodeShuangpinHelpcodeTriggerSemicolon.STORAGE, false)
        .putBoolean(SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.STORAGE, true)
        .apply()
}
