/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.data.RecentItems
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
        for (tab in listOf(PanelTab.RECENT, PanelTab.KAOMOJI, PanelTab.CLIPBOARD)) {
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
        assertEquals(emptyList<String>(), contents.items(PanelTab.CLIPBOARD, 0))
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
}
