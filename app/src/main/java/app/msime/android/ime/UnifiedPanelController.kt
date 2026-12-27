/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.content.res.Configuration
import android.view.View
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.core.PanelView
import app.msime.android.data.RecentItems
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.KeyboardPanel
import app.msime.android.panels.PanelTab
import app.msime.android.panels.UnifiedPanelView
import app.msime.android.privacy.RecordPermit

class UnifiedPanelController(
    private val environment: Environment,
    private val contents: PanelContents,
    private val history: ClipboardHistory,
    private val recents: RecentItems,
    private val permit: () -> RecordPermit?
) : KeyboardPanel,
    PanelView.Listener,
    ClipboardPanel.Listener {
    interface Environment {
        val context: Context

        fun popup(): KeyPopup?

        fun copy(text: String)

        fun notify(text: String)

        fun clipboardLimit(): Int

        fun clipboardEnabled(): Boolean

        fun openClipboardSettings()
    }

    private var tab = PanelTab.EMOJI
    private var category = 0
    private var actions: KeyboardPanel.Actions? = null

    private var created: UnifiedPanelView? = null

    private val panel: UnifiedPanelView
        get() = created?.takeIf { it.context === environment.context } ?: createView()

    override val title: String get() = environment.context.getString(R.string.panel_title)

    override val description: String get() = environment.context.getString(R.string.panel_description)

    override val view: View get() = panel

    override val listedInMenu = false

    override val asTallAsKeyboard: Boolean
        get() = environment.context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override val leastHeight: Int
        get() {
            if (!asTallAsKeyboard) return 0
            val metrics = environment.context.resources.displayMetrics
            val tappableKeys = Math.round(LOWEST_SIDEWAYS_DP * metrics.density)
            return minOf(tappableKeys, Math.round(metrics.heightPixels * KeyboardView.LANDSCAPE_SHARE))
        }

    fun show(next: PanelTab) {
        tab = next
        category = 0
        if (actions != null) render()
    }

    fun clipboardChanged() {
        if (actions != null && tab == PanelTab.CLIPBOARD) showClips()
    }

    private fun showClips() {
        if (environment.clipboardEnabled()) {
            panel.clips.setEntries(history.entryList())
        } else {
            panel.clips.showOff(history.entryList().isNotEmpty())
        }
    }

    fun refreshColors() {
        created?.refreshColors()
    }

    override fun opened(actions: KeyboardPanel.Actions) {
        this.actions = actions
        render()
    }

    override fun closed() {
        actions = null
    }

    private fun createView(): UnifiedPanelView = UnifiedPanelView(environment.context, ::show).also {
        it.picker.setListener(this)
        it.clips.setListener(this)
        created = it
    }

    private fun render() {
        panel.select(tab)
        if (tab == PanelTab.CLIPBOARD) {
            panel.hideNotice()
            history.setLimit(environment.clipboardLimit())
            showClips()
        } else {
            showGrid()
        }
    }

    private fun showGrid() = panel.showGrid(contents.categories(tab), category, contents.items(tab, category))

    override fun onTabSelected(index: Int) {
        category = index
        showGrid()
    }

    override fun onItemTap(index: Int, text: String) {
        actions?.commit(text)
        permit()?.let { recents.record(it, text) }
    }

    override fun onItemLongPress(index: Int, text: String) {
        environment.copy(text)
        environment.notify(environment.context.getString(R.string.panel_copied, text))
    }

    override fun onEntryTap(text: String) {
        val current = actions ?: return
        current.paste(text)
        current.close()
    }

    override fun onEntryLongPress(text: String) {
        val popup = environment.popup() ?: return
        val pinned = history.isPinned(text)
        val pinLabel = if (pinned) R.string.panel_unpin else R.string.panel_pin
        popup.showMenu(
            panel.clips,
            arrayListOf(
                KeyPopup.MenuItem(environment.context.getString(pinLabel)) {
                    history.setPinned(text, !pinned)
                    clipboardChanged()
                },
                KeyPopup.MenuItem(environment.context.getString(R.string.panel_delete)) {
                    history.remove(text)
                    clipboardChanged()
                }
            )
        )
    }

    override fun onTurnOn() = environment.openClipboardSettings()

    override fun onDeleteAll() {
        history.clear()
        clipboardChanged()
    }

    override fun onBackspace() {
        actions?.delete()
    }

    override fun onSpace() {
        actions?.space()
    }

    override fun onEnter() {
        actions?.enter()
    }

    override fun onClose() {
        actions?.close()
    }

    override fun onBackToKeyboard() = onClose()

    private companion object {
        const val LOWEST_SIDEWAYS_DP = 174
    }
}
