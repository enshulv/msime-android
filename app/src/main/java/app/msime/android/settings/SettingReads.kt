package app.msime.android.settings

import android.content.SharedPreferences

fun SharedPreferences.read(setting: BooleanSetting): Boolean = getBoolean(setting.storage, setting.fallback)

fun SharedPreferences.read(setting: IntSetting): Int = getInt(setting.storage, setting.fallback)

fun SharedPreferences.read(setting: LongSetting): Long = getLong(setting.storage, setting.fallback)

fun SharedPreferences.read(setting: StringSetting): String? = getString(setting.storage, setting.fallback)

fun SharedPreferences.choose(setting: ChoiceSetting): String =
    getString(setting.storage, null)?.takeIf { it in setting.choices } ?: setting.fallback

fun SettingsStore.read(setting: BooleanSetting): Boolean = getBool(setting.storage, setting.fallback)

fun SettingsStore.read(setting: IntSetting): Int = getInt(setting.storage, setting.fallback)

fun SettingsStore.read(setting: StringSetting): String? = getString(setting.storage, setting.fallback)

fun SettingsStore.choose(setting: ChoiceSetting): String =
    getString(setting.storage, null)?.takeIf { it in setting.choices } ?: setting.fallback
