/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import app.msime.android.R
import app.msime.android.panels.ToolbarOrder
import app.msime.android.panels.ToolbarRules
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import app.msime.android.settings.pageToast
import app.msime.android.theme.Design
import app.msime.android.theme.DesignRows
import app.msime.android.theme.Ui

class ToolbarSettingsActivity : SubPageActivity() {
    override val showLargeTitle = true
    private var shown: ToolbarArranger? = null

    override fun onResume() {
        super.onResume()
        val settings = ToolbarSettings(SettingsStore(this))
        shown?.update(stored(settings), settings.toolStates())
    }

    private fun stored(settings: ToolbarSettings): ToolbarOrder = ToolbarOrder.of(
        settings.toolbarItems(),
        ToolbarRules(SettingKeys.AndroidToolbarItems.DEFAULT, SettingKeys.AndroidToolbarItems.MAX_ITEMS)
    )

    override fun content(): View {
        val settings = ToolbarSettings(SettingsStore(this))
        val arranger = ToolbarArranger(
            this,
            stored(settings),
            settings.toolStates(),
            changed = { settings.setToolbarItems(it.ids) },
            full = { pageToast(R.string.toolbar_full) }
        )
        shown = arranger
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        val side = Ui.dp(this, Design.PAGE_INSET_DP)
        page.setPadding(side, 0, side, Ui.dp(this, Design.PAGE_BOTTOM_DP))
        page.addView(arranger.view)
        val note = DesignRows.bodyText(this, getString(R.string.one_handed_entry_note))
        DesignRows.lineHeight(note, Design.SUPPORTING_SP, 1.45f)
        val inset = Ui.dp(this, Design.SECTION_SIDE_DP)
        note.setPadding(inset, inset, inset, 0)
        page.addView(note)
        val scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false
        scroll.addView(page)
        return scroll
    }
}
