/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.data.RecentItems
import app.msime.android.packs.Pack
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.SymbolGroup
import app.msime.android.packs.SymbolTab
import app.msime.android.panels.PanelTab
import app.msime.android.testing.FakeContext
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Test

class PanelContentsTest {
    private var kaomojiReads = 0

    private val tables = object : PickerTables {
        override fun emojiCategories() = listOf("表情", "人物")

        override fun emoji(category: Int) = listOf(listOf("😀", "新"), listOf("👍"))[category]

        override fun kaomoji(): List<String> {
            kaomojiReads++
            return listOf("(>_<)", "(缺)")
        }

        override fun symbolGroups() = listOf("常用")

        override fun symbols(group: Int) = listOf("，", "缺")
    }
    private val recents = RecentItems(FakeContext())
    private val contents = PanelContents(tables, recents) { "缺" !in it && it != "新" }

    @Test
    fun onlyEmojiAndSymbolsHaveASecondRow() {
        assertEquals(listOf("表情", "人物"), contents.categories(PanelTab.EMOJI))
        assertEquals(listOf("常用"), contents.categories(PanelTab.SYMBOL))
        for (tab in listOf(PanelTab.RECENT, PanelTab.KAOMOJI)) {
            assertEquals(emptyList<String>(), contents.categories(tab))
        }
    }

    @Test
    fun everyTabLeavesOutWhatTheDeviceCannotDraw() {
        recents.record(permit, "缺")
        recents.record(permit, "新")
        recents.record(permit, "😀")
        assertEquals(listOf("😀"), contents.items(PanelTab.RECENT, 0))
        assertEquals(listOf("😀"), contents.items(PanelTab.EMOJI, 0))
        assertEquals(listOf("👍"), contents.items(PanelTab.EMOJI, 1))
        assertEquals(listOf("(>_<)"), contents.items(PanelTab.KAOMOJI, 0))
        assertEquals(listOf("，"), contents.items(PanelTab.SYMBOL, 0))
    }

    @Test
    fun aCategoryOutOfRangeShowsNothing() {
        assertEquals(emptyList<String>(), contents.items(PanelTab.EMOJI, 2))
        assertEquals(emptyList<String>(), contents.items(PanelTab.SYMBOL, -1))
    }

    @Test
    fun theKaomojiTableIsReadOnce() {
        contents.items(PanelTab.KAOMOJI, 0)
        contents.items(PanelTab.KAOMOJI, 0)
        assertEquals(1, kaomojiReads)
    }

    private fun symbolSet(id: String, name: String, vararg groups: SymbolGroup) = Pack(
        PackKind.SYMBOL_SET,
        id,
        name,
        "1",
        "CC0-1.0",
        null,
        null,
        PackContent.SymbolSet(groups.toList())
    )

    private fun group(tab: SymbolTab, title: String, vararg items: String) =
        SymbolGroup(tab, title, null, items.toList())

    private var installed = listOf(
        symbolSet(
            "z",
            "乙包",
            group(SymbolTab.SYMBOLS, "一", "→", "缺"),
            group(SymbolTab.KAOMOJI, "喜", "(^o^)"),
            group(SymbolTab.SYMBOLS, "二", "←", "→")
        ),
        symbolSet("a", "甲包", group(SymbolTab.SYMBOLS, "一", "★"))
    )

    private val packed = PanelContents(tables, recents, { use -> use(installed) }, "颜文字") { "缺" !in it }

    @Test
    fun symbolPacksFollowTheBuiltInGroupsByName() {
        packed.refresh()
        assertEquals(listOf("常用", "乙包", "甲包"), packed.categories(PanelTab.SYMBOL))
        assertEquals(listOf("，"), packed.items(PanelTab.SYMBOL, 0))
        assertEquals(listOf("→", "←", "→"), packed.items(PanelTab.SYMBOL, 1))
        assertEquals(listOf("★"), packed.items(PanelTab.SYMBOL, 2))
        assertEquals(emptyList<String>(), packed.items(PanelTab.SYMBOL, 3))
    }

    @Test
    fun eachKaomojiGroupOfAPackGetsItsOwnCategoryAfterTheBuiltInOne() {
        packed.refresh()
        assertEquals(listOf("颜文字", "喜"), packed.categories(PanelTab.KAOMOJI))
        assertEquals(listOf("(>_<)"), packed.items(PanelTab.KAOMOJI, 0))
        assertEquals(listOf("(^o^)"), packed.items(PanelTab.KAOMOJI, 1))
    }

    @Test
    fun aRedrawIsAskedForOnlyWhenThePacksShowSomethingElse() {
        var redraws = 0
        packed.refresh { redraws++ }
        packed.refresh { redraws++ }
        assertEquals(1, redraws)

        installed = emptyList()
        packed.refresh { redraws++ }

        assertEquals(2, redraws)
    }

    @Test
    fun packsAreReadAgainWhenThePanelOpens() {
        packed.refresh()
        installed = emptyList()
        assertEquals(3, packed.categories(PanelTab.SYMBOL).size)
        packed.refresh()
        assertEquals(listOf("常用"), packed.categories(PanelTab.SYMBOL))
        assertEquals(emptyList<String>(), packed.categories(PanelTab.KAOMOJI))
        assertEquals(listOf("(>_<)"), packed.items(PanelTab.KAOMOJI, 0))
    }

    @Test
    fun theUsualMarksKeepTheirPlacesAheadOfWhatWasUsed() {
        recents.recordSymbol(permit, "。")
        recents.recordSymbol(permit, "※")
        for ((chinese, row) in listOf(
            true to listOf("，", "。", "？", "！", "、", "：", "；", "……"),
            false to listOf(",", ".", "?", "!", "'", "\"", ":", ";")
        )) {
            val common = PanelContents(tables, recents, common = CommonSymbols("常用", { chinese })) { true }

            val items = common.items(PanelTab.SYMBOL, 0)

            assertEquals(row, items.take(row.size))
            assertEquals("※", items[row.size])
            assertEquals(items.distinct(), items)
            assertEquals(true, common.isCommon(PanelTab.SYMBOL, 0))
            assertEquals(false, common.isCommon(PanelTab.SYMBOL, 1))
        }
    }
}
