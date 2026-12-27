/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.data.RecentItems
import app.msime.android.panels.PanelTab

interface PickerTables {
    fun emojiCategories(): List<String>

    fun emoji(category: Int): List<String>

    fun kaomoji(): List<String>

    fun symbolGroups(): List<String>

    fun symbols(group: Int): List<String>
}

class PanelContents(
    private val tables: PickerTables,
    private val recents: RecentItems,
    private val displayable: (String) -> Boolean
) {
    private val kaomoji by lazy { tables.kaomoji().filter(displayable) }

    fun categories(tab: PanelTab): List<String> = when (tab) {
        PanelTab.EMOJI -> tables.emojiCategories()
        PanelTab.SYMBOL -> tables.symbolGroups()
        else -> emptyList()
    }

    fun items(tab: PanelTab, category: Int): List<String> = when (tab) {
        PanelTab.RECENT -> recents.list().filter(displayable)

        PanelTab.EMOJI, PanelTab.SYMBOL ->
            if (category in categories(tab).indices) tableItems(tab, category) else emptyList()

        PanelTab.KAOMOJI -> kaomoji

        PanelTab.CLIPBOARD -> emptyList()
    }

    private fun tableItems(tab: PanelTab, category: Int): List<String> {
        val entries = if (tab == PanelTab.EMOJI) tables.emoji(category) else tables.symbols(category)
        return entries.filter(displayable)
    }
}
