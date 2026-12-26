/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class VimAppList(private val settings: SettingsStore) {
    fun rows(installed: List<String>): List<Pair<String, Boolean>> {
        val chosen = chosen()
        val checked = installed.filter { it in chosen }
        return (checked + (chosen - checked.toSet())).map { it to true } +
            (installed - chosen).map { it to false }
    }

    fun set(app: String, on: Boolean) {
        val chosen = chosen()
        val next = if (on) chosen + app else chosen - app
        settings.setString(
            SettingKeys.InputVimModeApps.STORAGE,
            next.joinToString(SettingKeys.InputVimModeApps.SEPARATOR)
        )
    }

    fun add(text: String): Boolean {
        val app = text.trim()
        if (!PACKAGE.matches(app)) return false
        set(app, true)
        return true
    }

    private fun chosen(): Set<String> = settings.getString(SettingKeys.InputVimModeApps.STORAGE, "").orEmpty()
        .split(SettingKeys.InputVimModeApps.SEPARATOR)
        .filter { it.isNotEmpty() }
        .toSet()

    private companion object {
        val PACKAGE = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
    }
}
