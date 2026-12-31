/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.data.RecentItems
import app.msime.android.packs.Pack
import app.msime.android.packs.PackContent
import app.msime.android.packs.SymbolGroup
import app.msime.android.packs.SymbolTab
import app.msime.android.panels.PanelTab

interface PickerTables {
    fun emojiCategories(): List<String>

    fun emoji(category: Int): List<String>

    fun kaomoji(): List<String>

    fun symbolGroups(): List<String>

    fun symbols(group: Int): List<String>
}

private val CHINESE_COMMON = listOf(
    "，", "。", "？", "！", "、", "：", "；", "……", "“”", "‘’", "（）", "《》", "【】", "「」", "——", "～",
    "·", "@", "#", "￥", "%", "&", "*", "+", "-", "=", "/", "_", "……", "『』", "〔〕", "|"
)
private val ENGLISH_COMMON = listOf(
    ",", ".", "?", "!", "'", "\"", ":", ";", "()", "[]", "{}", "<", ">", "-", "_", "+",
    "=", "@", "#", "$", "%", "&", "*", "/", "\\", "|", "~", "...", "^", "`"
)

private const val NEAREST_ROW = 8

class CommonSymbols(val title: String, val chinese: () -> Boolean)

class PanelContents(
    private val tables: PickerTables,
    private val recents: RecentItems,
    private val symbolSets: ((List<Pack>) -> Unit) -> Unit = {},
    private val kaomojiTitle: String = "",
    private val common: CommonSymbols? = null,
    private val displayable: (String) -> Boolean
) {
    private data class Category(val title: String, val items: List<String>)

    private val kaomoji by lazy { tables.kaomoji().filter(displayable) }
    private var packSymbols = emptyList<Category>()
    private var packKaomoji = emptyList<Category>()

    fun refresh(changed: () -> Unit = {}) = symbolSets {
        val before = packSymbols to packKaomoji
        show(it)
        if (before != packSymbols to packKaomoji) changed()
    }

    private fun show(listed: List<Pack>) {
        val packs = listed.sortedWith(compareBy({ it.name }, { it.id }))
        packSymbols = packs.mapNotNull { pack ->
            val items = groups(pack, SymbolTab.SYMBOLS).flatMap { it.items }
            if (items.isEmpty()) null else Category(pack.name, items)
        }
        packKaomoji = packs.flatMap { groups(it, SymbolTab.KAOMOJI) }.map { Category(it.title, it.items) }
    }

    private fun groups(pack: Pack, tab: SymbolTab): List<SymbolGroup> =
        (pack.content as? PackContent.SymbolSet)?.groups.orEmpty().filter { it.tab == tab }

    fun categories(tab: PanelTab): List<String> = when (tab) {
        PanelTab.EMOJI -> tables.emojiCategories()

        PanelTab.SYMBOL ->
            listOfNotNull(common?.title) + tables.symbolGroups() + packSymbols.map { it.title }

        PanelTab.KAOMOJI ->
            if (packKaomoji.isEmpty()) emptyList() else listOf(kaomojiTitle) + packKaomoji.map { it.title }

        PanelTab.RECENT -> emptyList()
    }

    fun items(tab: PanelTab, category: Int): List<String> = when (tab) {
        PanelTab.RECENT -> recents.list().filter(displayable)

        PanelTab.EMOJI, PanelTab.SYMBOL ->
            if (category in categories(tab).indices) tableItems(tab, category) else emptyList()

        PanelTab.KAOMOJI ->
            if (category == 0) kaomoji else packItems(packKaomoji, category - 1)
    }

    fun recent(tab: PanelTab): List<String> = when (tab) {
        PanelTab.SYMBOL -> recents.symbols()
        PanelTab.KAOMOJI -> recents.list().filter { it in everyKaomoji() }
        PanelTab.EMOJI -> recents.list().filter { it in everyEmoji }
        PanelTab.RECENT -> recents.list()
    }.filter(displayable)

    private val everyEmoji by lazy { tables.emojiCategories().indices.flatMap(tables::emoji).toSet() }

    private fun everyKaomoji() = kaomoji.toSet() + packKaomoji.flatMap { it.items }

    fun shown(items: List<String>): List<String> = items.filter(displayable)

    private fun tableItems(tab: PanelTab, category: Int): List<String> {
        if (tab == PanelTab.EMOJI) return tables.emoji(category).filter(displayable)
        common?.let { if (category == 0) return commonItems(it) }
        val group = if (common == null) category else category - 1
        val builtIn = tables.symbolGroups().size
        if (group >= builtIn) return packItems(packSymbols, group - builtIn)
        return tables.symbols(group).filter(displayable)
    }

    fun isCommon(tab: PanelTab, category: Int): Boolean = tab == PanelTab.SYMBOL && common != null && category == 0

    private fun commonItems(common: CommonSymbols): List<String> {
        val usual = if (common.chinese()) CHINESE_COMMON else ENGLISH_COMMON
        return (usual.take(NEAREST_ROW) + recents.symbols() + usual).distinct().filter(displayable)
    }

    private fun packItems(categories: List<Category>, index: Int): List<String> =
        categories.getOrNull(index)?.items.orEmpty().filter(displayable)
}
