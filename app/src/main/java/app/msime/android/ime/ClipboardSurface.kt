/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.content.Intent
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore

fun ClipboardPanel.show(history: ClipboardHistory, settings: SettingsStore) {
    onTurnOn = { context.openClipboardSwitch() }
    if (!settings.clipboardEnabled()) return showOff(history.entryList().isNotEmpty())
    history.setLimit(settings.clipboardLimit())
    setEntries(history.entryList())
}

private fun Context.openClipboardSwitch() {
    startActivity(
        Intent(this, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, SettingPage.DATA.name)
            .putExtra(SettingsActivity.EXTRA_ANCHOR, SettingKeys.UtilityClipboardHistory.KEY)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}
