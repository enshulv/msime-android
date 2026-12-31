/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.panels.ToolbarEditorView
import app.msime.android.panels.ToolbarOrder
import app.msime.android.panels.ToolbarRules
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import app.msime.android.settings.pageToast
import app.msime.android.theme.Ui

class ToolbarSettingsActivity : SubPageActivity() {
    override val showLargeTitle = true
    private var shown: ToolbarEditorView? = null

    override fun onResume() {
        super.onResume()
        shown?.update(ToolbarSettings(SettingsStore(this)).toolStates())
    }

    override fun content(): View {
        val settings = ToolbarSettings(SettingsStore(this))
        val rules = ToolbarRules(SettingKeys.AndroidToolbarItems.DEFAULT, SettingKeys.AndroidToolbarItems.MAX_ITEMS)
        val editor = ToolbarEditorView(this)
        editor.listener = object : ToolbarEditorView.Listener {
            override fun onChanged(ids: List<String>) = settings.setToolbarItems(ids)

            override fun onFull() {
                this@ToolbarSettingsActivity.pageToast(R.string.toolbar_full)
            }

            override fun onDone() = finish()
        }
        editor.show(ToolbarOrder.of(settings.toolbarItems(), rules), settings.toolStates())
        shown = editor
        val note = TextView(this)
        note.setText(R.string.one_handed_entry_note)
        val padding = Ui.dp(this, 16f)
        note.setPadding(padding, padding, padding, padding)
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.addView(editor, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        page.addView(note)
        return page
    }
}
