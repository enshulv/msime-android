/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import org.json.JSONException
import org.json.JSONObject

class ToolbarSettings(private val store: SettingsStore) {
    private fun stored(key: String): Any? = store.raw().all[key]

    fun candidateBarHeightPercent(): Int {
        val value = stored(SettingKeys.AndroidCandidateBarHeight.STORAGE) as? Int
        return (value ?: SettingKeys.AndroidCandidateBarHeight.DEFAULT)
            .coerceIn(SettingKeys.AndroidCandidateBarHeight.MIN, SettingKeys.AndroidCandidateBarHeight.MAX)
    }

    fun setCandidateBarHeightPercent(percent: Int) =
        store.setInt(SettingKeys.AndroidCandidateBarHeight.STORAGE, percent)

    fun oneHanded(): String = SettingKeys.AndroidOneHanded.read(stored(SettingKeys.AndroidOneHanded.STORAGE) as? String)

    fun setOneHanded(value: String) = store.setString(SettingKeys.AndroidOneHanded.STORAGE, value)

    fun toolbarItems(): List<String> {
        val value = stored(SettingKeys.AndroidToolbarItems.STORAGE) as? String
            ?: return SettingKeys.AndroidToolbarItems.DEFAULT
        return value.split(SettingKeys.AndroidToolbarItems.SEPARATOR).filter { it.isNotEmpty() }
    }

    fun setToolbarItems(ids: List<String>) = store.setString(
        SettingKeys.AndroidToolbarItems.STORAGE,
        ids.joinToString(SettingKeys.AndroidToolbarItems.SEPARATOR)
    )

    fun pinyinSwipeSymbols(): Map<String, String> {
        val value = stored(SettingKeys.AndroidPinyinSwipeSymbols.STORAGE) as? String ?: return emptyMap()
        val table = try {
            JSONObject(value)
        } catch (ignored: JSONException) {
            return emptyMap()
        }
        return SettingKeys.AndroidPinyinSwipeSymbols.KEYS.mapNotNull { key ->
            val symbol = table.opt(key) as? String ?: return@mapNotNull null
            val length = symbol.codePointCount(0, symbol.length)
            if (length > SettingKeys.AndroidPinyinSwipeSymbols.MAX_VALUE_LENGTH) null else key to symbol
        }.toMap()
    }

    fun setPinyinSwipeSymbols(symbols: Map<String, String>) = store.setString(
        SettingKeys.AndroidPinyinSwipeSymbols.STORAGE,
        JSONObject(symbols).toString()
    )
}
