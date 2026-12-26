package app.msime.android.settings

import android.content.SharedPreferences

private const val MIGRATED = "helpcode_scheme_migrated"

private val MIGRATED_KEYS = listOf(
    SettingKeys.HelpcodeQuanpinHelpcode.STORAGE,
    SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcode.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcodeDirect.STORAGE,
    SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.STORAGE
)

fun migrateHelpcodeSettings(prefs: SharedPreferences) {
    val old = SettingKeys.AndroidHelpcodeScheme
    if (!prefs.contains(old.STORAGE)) return
    val chosen = prefs.getInt(old.STORAGE, old.DEFAULT)
    val followed = prefs.contains(MIGRATED)
    if (followed && prefs.getInt(MIGRATED, old.DEFAULT) == chosen) return
    val editor = prefs.edit().putInt(MIGRATED, chosen)
    val scheme = old.VALUES.getOrNull(chosen)
    if (chosen > old.DEFAULT && scheme != null) {
        editor.putBoolean(SettingKeys.HelpcodeQuanpinHelpcode.STORAGE, true)
            .putString(SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE, scheme)
            .putBoolean(SettingKeys.HelpcodeShuangpinHelpcode.STORAGE, true)
            .putString(SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE, scheme)
            .putBoolean(SettingKeys.HelpcodeShuangpinHelpcodeDirect.STORAGE, false)
            .putBoolean(SettingKeys.HelpcodeShuangpinHelpcodeTriggerUppercase.STORAGE, true)
    } else if (followed) {
        MIGRATED_KEYS.forEach { editor.remove(it) }
    }
    editor.apply()
}
