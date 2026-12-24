/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class ClipboardSwitch(private val context: Context) {
    private val settings = SettingsStore(context)

    fun entriesLostByDisabling(): Int = ClipboardHistory(context).entryList().size

    fun set(enabled: Boolean) {
        if (!enabled && settings.clipboardEnabled()) ClipboardHistory(context).clear()
        settings.setBool(SettingKeys.UtilityClipboardHistory.STORAGE, enabled)
    }
}
