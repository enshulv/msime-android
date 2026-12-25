/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class LanguageState(private val settings: SettingsStore) {
    var mode = MsimeEngine.MODE_CHINESE
        private set
    private var password = false
    private var chosenHere: Int? = null

    val direct: Boolean
        get() = password && mode == MsimeEngine.MODE_ENGLISH

    fun enter(password: Boolean, restarting: Boolean) {
        if (!(restarting && password && this.password)) chosenHere = null
        this.password = password
        refresh()
    }

    fun refresh(): Int {
        mode = if (password) chosenHere ?: MsimeEngine.MODE_ENGLISH else saved()
        return mode
    }

    fun toggle(): Int {
        mode = if (mode == MsimeEngine.MODE_CHINESE) MsimeEngine.MODE_ENGLISH else MsimeEngine.MODE_CHINESE
        if (password) {
            chosenHere = mode
        } else {
            settings.setBool(SettingsStore.K_ENGLISH_MODE, mode == MsimeEngine.MODE_ENGLISH)
        }
        return mode
    }

    private fun saved(): Int = when {
        settings.getBool(SettingKeys.InputMode.STORAGE, SettingKeys.InputMode.DEFAULT) -> MsimeEngine.MODE_JAPANESE
        settings.getBool(SettingsStore.K_ENGLISH_MODE, false) -> MsimeEngine.MODE_ENGLISH
        else -> MsimeEngine.MODE_CHINESE
    }
}
