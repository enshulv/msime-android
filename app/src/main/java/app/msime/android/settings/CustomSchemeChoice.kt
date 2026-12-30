/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

enum class HelpcodeUse { QUANPIN, SHUANGPIN }

class CustomSchemeChoice(private val settings: SettingsStore) {
    fun customLayout(): String? = settings.getString(SettingKeys.AndroidShuangpinCustom.STORAGE, null)
        ?.takeIf { it.startsWith(PREFIX) }
        ?.removePrefix(PREFIX)

    fun useLayout(name: String) = settings.setString(SettingKeys.AndroidShuangpinCustom.STORAGE, PREFIX + name)

    fun useBuiltinLayout(index: Int) {
        clearCustomLayout()
        settings.setShuangpinScheme(index)
    }

    fun clearCustomLayout() = settings.setString(SettingKeys.AndroidShuangpinCustom.STORAGE, "")

    fun forgetLayout(name: String) {
        if (customLayout() == name) useBuiltinLayout(SettingKeys.InputShuangpinSchema.DEFAULT)
    }

    fun table(use: HelpcodeUse): String = when (use) {
        HelpcodeUse.QUANPIN -> SettingKeys.HelpcodeQuanpinHelpcodeSchema.let {
            it.read(settings.getString(it.STORAGE, null))
        }

        HelpcodeUse.SHUANGPIN -> SettingKeys.HelpcodeShuangpinHelpcodeSchema.let {
            it.read(settings.getString(it.STORAGE, null))
        }
    }

    fun useTable(use: HelpcodeUse, schema: String) {
        val storage = when (use) {
            HelpcodeUse.QUANPIN -> SettingKeys.HelpcodeQuanpinHelpcodeSchema.STORAGE
            HelpcodeUse.SHUANGPIN -> SettingKeys.HelpcodeShuangpinHelpcodeSchema.STORAGE
        }
        settings.setString(storage, schema)
    }

    fun tableName(use: HelpcodeUse): String = table(use).let { if (it in WITHDRAWN_TABLES) PREFIX + it else it }

    fun forgetTable(name: String) {
        HelpcodeUse.values()
            .filter { table(it) == PREFIX + name }
            .forEach { useTable(it, FALLBACK_TABLE) }
    }

    companion object {
        const val PREFIX = "custom/"
        const val FALLBACK_TABLE = "ziranma"
        val WITHDRAWN_TABLES = listOf("shouyouplus", "jiajia", "lantian")
    }
}
