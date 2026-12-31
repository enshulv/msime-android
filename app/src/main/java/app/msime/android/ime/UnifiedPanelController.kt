/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.view.View
import app.msime.android.R
import app.msime.android.core.PanelView
import app.msime.android.data.RecentItems
import app.msime.android.keyboard.KeyboardView
import app.msime.android.panels.KeyboardPanel
import app.msime.android.panels.PanelTab
import app.msime.android.panels.UnifiedPanelView
import app.msime.android.privacy.RecordPermit

class UnifiedPanelController(
    private val environment: Environment,
    private val contents: PanelContents,
    private val recents: RecentItems,
    val search: PanelSearch? = null,
    private val permit: () -> RecordPermit?
) : KeyboardPanel,
    PanelView.Listener {
    interface Environment {
        val context: Context

        fun copy(text: String)

        fun notify(text: String)

        val keys: KeyboardView? get() = null
    }

    private var tab = PanelTab.EMOJI
    private var category = 0
    private var actions: KeyboardPanel.Actions? = null
    private var locked = false

    private var created: UnifiedPanelView? = null

    private val panel: UnifiedPanelView
        get() = created?.takeIf { it.context === environment.context } ?: createView()

    override val title: String get() = environment.context.getString(R.string.panel_title)

    override val description: String get() = environment.context.getString(R.string.panel_description)

    override val view: View get() = panel

    override val listedInMenu = false

    override val coversTopRow = true

    fun show(next: PanelTab) {
        tab = next
        category = 0
        if (actions != null) render()
    }

    fun refreshColors() {
        created?.refreshColors()
    }

    override fun opened(actions: KeyboardPanel.Actions) {
        this.actions = actions
        render()
        contents.refresh {
            if (this.actions != null) panel.keepingPage(::showGrid)
        }
    }

    override fun closed() {
        actions = null
        locked = false
    }

    private fun createView(): UnifiedPanelView = UnifiedPanelView(environment.context, ::show).also {
        it.picker.setListener(this)
        created = it
    }

    private fun render() {
        panel.select(tab)
        panel.picker.followKeys(environment.keys)
        showGrid()
    }

    private fun showGrid() {
        showKeys()
        panel.showGrid(
            contents.categories(tab),
            category,
            contents.items(tab, category),
            contents.isCommon(tab, category)
        )
    }

    override fun onTabSelected(index: Int) {
        category = index
        showGrid()
    }

    override fun onItemTap(index: Int, text: String) {
        val symbol = tab == PanelTab.SYMBOL
        val actions = actions
        actions?.commit(text)
        recents.remember(permit(), tab, text)
        if (symbol && !locked) actions?.returnToLetters()
    }

    override fun onToggleLock() = lock(!locked)

    fun lock(on: Boolean) {
        locked = on
        showKeys()
    }

    private fun showKeys() {
        val searchable = search != null && tab != PanelTab.RECENT
        panel.picker.setKeys(locked.takeIf { tab == PanelTab.SYMBOL }, searchable)
    }

    override fun onSearch() {
        search?.start(tab, locked)
    }

    override fun onItemLongPress(index: Int, text: String) {
        environment.copy(text)
        environment.notify(environment.context.getString(R.string.panel_copied, text))
    }

    override fun onBackspace() {
        actions?.delete()
    }

    override fun onPunctuation(ascii: Char) {
        val actions = actions ?: return
        actions.punctuate(ascii)
        if (!locked) actions.returnToLetters()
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
}

internal fun RecentItems.remember(permit: RecordPermit?, tab: PanelTab, text: String) {
    if (permit == null) return
    if (tab == PanelTab.SYMBOL) recordSymbol(permit, text) else record(permit, text)
}
