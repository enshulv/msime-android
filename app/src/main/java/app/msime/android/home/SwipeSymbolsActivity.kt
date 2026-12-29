/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.view.View
import android.widget.ScrollView
import app.msime.android.keyboard.SwipeTable
import app.msime.android.panels.SwipeSymbolEditorView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import app.msime.android.settings.read

class SwipeSymbolsActivity : SubPageActivity() {
    override fun content(): View {
        val store = SettingsStore(this)
        val settings = ToolbarSettings(store)
        val editor = SwipeSymbolEditorView(this)
        editor.onChanged = settings::setPinyinSwipeSymbols
        editor.show(
            SwipeTable(settings.pinyinSwipeSymbols()),
            store.read(SettingKeys.AndroidChinesePunctuation)
        )
        return ScrollView(this).apply { addView(editor) }
    }
}
