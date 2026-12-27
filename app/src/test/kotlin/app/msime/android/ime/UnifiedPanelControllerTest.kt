/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.core.PanelView
import app.msime.android.data.RecentItems
import app.msime.android.packs.Pack
import app.msime.android.packs.PackContent
import app.msime.android.packs.PackKind
import app.msime.android.packs.SymbolGroup
import app.msime.android.packs.SymbolTab
import app.msime.android.panels.KeyboardPanel
import app.msime.android.panels.PanelTab
import app.msime.android.panels.UnifiedPanelView
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class UnifiedPanelControllerTest {
    private val calls = mutableListOf<String>()
    private var recording = true
    private var keepingClips = true
    private var emojiCategories = listOf("表情", "人物")

    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val history = ClipboardHistory(activity).also { it.clear() }
    private val recents = RecentItems(activity)

    private val tables = object : PickerTables {
        override fun emojiCategories() = this@UnifiedPanelControllerTest.emojiCategories

        override fun emoji(category: Int) = listOf(listOf("😀", "😃", "😄"), listOf("👍"))[category]

        override fun kaomoji() = listOf("(>_<)", "(^_^)")

        override fun symbolGroups() = listOf("常用", "数学")

        override fun symbols(group: Int) = listOf(listOf("，", "。", "？", "！"), listOf("＋"))[group]
    }

    private val actions = object : KeyboardPanel.Actions {
        override fun refresh() {
            calls.add("refresh")
        }

        override fun commit(text: String) {
            calls.add("commit $text")
        }

        override fun close() {
            calls.add("close")
        }

        override fun delete() {
            calls.add("delete")
        }

        override fun space() {
            calls.add("space")
        }

        override fun enter() {
            calls.add("enter")
        }

        override fun paste(text: String) {
            calls.add("paste $text")
        }
    }

    private val environment = object : UnifiedPanelController.Environment {
        override val context = activity

        override fun popup() = null

        override fun copy(text: String) {
            calls.add("copy $text")
        }

        override fun notify(text: String) {
            calls.add("notify $text")
        }

        override fun clipboardLimit() = 50

        override fun clipboardEnabled() = keepingClips

        override fun openClipboardSettings() {
            calls.add("open clipboard settings")
        }
    }

    private val controller =
        UnifiedPanelController(environment, PanelContents(tables, recents) { true }, history, recents) {
            permit.takeIf { recording }
        }
    private val view get() = controller.view as UnifiedPanelView

    private fun open(tab: PanelTab) {
        controller.show(tab)
        controller.opened(actions)
    }

    private fun texts(root: View = view): List<TextView> = when {
        root.visibility != View.VISIBLE -> emptyList()
        root is TextView -> listOf(root)
        root is ViewGroup -> (0 until root.childCount).flatMap { texts(root.getChildAt(it)) }
        else -> emptyList()
    }

    private fun click(label: String) = texts().first { it.text.toString() == label }.performClick()

    private fun labels() = texts().map { it.text.toString() }

    private fun gridCount() = picker(view)!!.itemCount()

    private fun picker(root: View): PanelView? = when {
        root.visibility != View.VISIBLE -> null
        root is PanelView -> root
        root is ViewGroup -> (0 until root.childCount).firstNotNullOfOrNull { picker(root.getChildAt(it)) }
        else -> null
    }

    @Test
    fun theFiveTabsAreInAFixedOrder() {
        open(PanelTab.EMOJI)
        assertEquals(
            listOf("最近使用", "表情", "颜文字", "符号", "剪贴板"),
            labels().take(5)
        )
    }

    @Test
    fun aTabShowsItsOwnContentAndSecondRow() {
        open(PanelTab.EMOJI)
        assertEquals(3, gridCount())
        click("人物")
        assertEquals(1, gridCount())
        click("符号")
        assertEquals(4, gridCount())
        click("数学")
        assertEquals(1, gridCount())
        click("颜文字")
        assertEquals(2, gridCount())
        assertEquals(false, "数学" in labels())
    }

    @Test
    fun comingBackToATabStartsAtItsFirstCategory() {
        open(PanelTab.EMOJI)
        click("人物")
        click("颜文字")
        click("表情")
        assertEquals(3, gridCount())
    }

    @Test
    fun anEntryPointCanSwitchTheTabOfAnOpenPanel() {
        open(PanelTab.EMOJI)
        controller.show(PanelTab.SYMBOL)
        assertEquals(4, gridCount())
    }

    @Test
    fun aTappedItemIsCommittedAndRecordedWithoutClosing() {
        open(PanelTab.EMOJI)
        controller.onItemTap(1, "😃")
        assertEquals(listOf("commit 😃"), calls)
        assertEquals(listOf("😃"), recents.list())
    }

    @Test
    fun theRecentTabIsNotReorderedUnderTheFinger() {
        recents.record(permit, "😀")
        open(PanelTab.RECENT)
        assertEquals(1, gridCount())
        controller.onItemTap(0, "😄")
        assertEquals(1, gridCount())
        click("表情")
        click("最近使用")
        assertEquals(2, gridCount())
    }

    @Test
    fun nothingIsRecordedInASensitiveEditor() {
        recording = false
        open(PanelTab.KAOMOJI)
        controller.onItemTap(0, "(>_<)")
        assertEquals(listOf("commit (>_<)"), calls)
        assertEquals(emptyList<String>(), recents.list())
    }

    @Test
    fun anEmptyTabSaysSo() {
        open(PanelTab.RECENT)
        assertEquals(true, "还没有最近使用" in labels())
        emojiCategories = emptyList()
        click("表情")
        assertEquals(true, "暂无内容" in labels())
        click("符号")
        assertEquals(false, "暂无内容" in labels())
    }

    @Test
    fun holdingAnItemCopiesIt() {
        open(PanelTab.SYMBOL)
        controller.onItemLongPress(0, "，")
        assertEquals(listOf("copy ，", "notify 已复制：，"), calls)
    }

    @Test
    fun aClipboardEntryIsPastedAndThePanelCloses() {
        history.add(permit, "hello")
        open(PanelTab.CLIPBOARD)
        assertEquals(true, "hello" in labels())
        click("hello")
        assertEquals(listOf("paste hello", "close"), calls)
        assertEquals(emptyList<String>(), recents.list())
    }

    @Test
    fun clearingAndNewCopiesShowAtOnce() {
        history.add(permit, "one")
        open(PanelTab.CLIPBOARD)
        history.add(permit, "two")
        controller.clipboardChanged()
        assertEquals(true, "two" in labels())
        click("清空")
        assertEquals(emptyList<String>(), history.entries())
        assertEquals(false, "one" in labels())
    }

    @Test
    fun theBottomRowActsOnTheEditor() {
        open(PanelTab.EMOJI)
        click("删除")
        click("空格")
        click("回车")
        click("ABC")
        assertEquals(listOf("delete", "space", "enter", "close"), calls)
    }

    @Test
    fun theClipboardTabHasTheSameBottomRow() {
        open(PanelTab.CLIPBOARD)
        click("删除")
        click("ABC")
        assertEquals(listOf("delete", "close"), calls)
    }

    @Test
    fun itStaysOutOfTheMenuListBecauseTheMenuHasItsOwnEntries() {
        assertEquals(false, controller.listedInMenu)
    }

    private fun shownTexts(root: View): List<TextView> = when {
        root.visibility != View.VISIBLE -> emptyList()
        root is TextView -> listOf(root)
        root is ViewGroup -> (0 until root.childCount).flatMap { shownTexts(root.getChildAt(it)) }
        else -> emptyList()
    }

    private fun clipboardTab(): List<TextView> {
        val controller =
            UnifiedPanelController(environment, PanelContents(tables, recents) { true }, history, recents) { permit }
        controller.show(PanelTab.CLIPBOARD)
        controller.opened(actions)
        return shownTexts(controller.view)
    }

    @Test
    fun theClipboardTabSaysRecordingIsOffAndLeadsToTheSetting() {
        history.add(permit, "之前复制的")
        keepingClips = false

        val shown = clipboardTab()

        assertTrue(shown.any { it.text.toString() == "剪贴板历史没有打开" })
        assertFalse(shown.any { it.text.toString() == "之前复制的" })
        shown.single { it.text.toString() == "去打开" }.performClick()
        assertEquals(listOf("open clipboard settings"), calls)
    }

    @Test
    fun theClipboardTabWithRecordingOnOffersNoSwitch() {
        history.add(permit, "之前复制的")

        val shown = clipboardTab()

        assertTrue(shown.any { it.text.toString() == "之前复制的" })
        assertFalse(shown.any { it.text.toString() == "去打开" })
    }

    @Test
    fun historyLeftFromBeforeCanStillBeClearedWhileRecordingIsOff() {
        history.add(permit, "之前复制的")
        keepingClips = false
        val controller =
            UnifiedPanelController(environment, PanelContents(tables, recents) { true }, history, recents) { permit }
        controller.show(PanelTab.CLIPBOARD)
        controller.opened(actions)

        shownTexts(controller.view).single { it.text.toString() == "清空" }.performClick()

        assertEquals(emptyList<String>(), history.entries())
        assertFalse(shownTexts(controller.view).any { it.text.toString() == "清空" })
    }

    @Test
    fun symbolPacksThatArriveAfterThePanelOpenedAreShown() {
        var arrive: (() -> Unit)? = null
        val pack = Pack(
            PackKind.SYMBOL_SET,
            "a",
            "甲包",
            "1.0.0",
            "CC0-1.0",
            null,
            null,
            PackContent.SymbolSet(listOf(SymbolGroup(SymbolTab.SYMBOLS, "箭头", null, listOf("→"))))
        )
        val contents = PanelContents(tables, recents, { use -> arrive = { use(listOf(pack)) } }) { true }
        val late = UnifiedPanelController(environment, contents, history, recents) { permit }
        late.show(PanelTab.SYMBOL)
        late.opened(actions)
        val shown = late.view as UnifiedPanelView
        assertTrue(texts(shown).none { it.text.toString() == "甲包" })

        requireNotNull(arrive).invoke()

        assertTrue(texts(shown).any { it.text.toString() == "甲包" })
    }

    @Test
    fun symbolPacksThatChangeWhileThePanelIsOpenKeepThePage() {
        fun pack(id: String, name: String, items: List<String>) = Pack(
            PackKind.SYMBOL_SET,
            id,
            name,
            "1.0.0",
            "CC0-1.0",
            null,
            null,
            PackContent.SymbolSet(listOf(SymbolGroup(SymbolTab.SYMBOLS, name, null, items)))
        )
        val long = pack("a", "甲包", (1..60).map { "$it" })
        var installed = listOf(long)
        var arrive: (() -> Unit)? = null
        val contents = PanelContents(tables, recents, { use -> arrive = { use(installed) } }) { true }
        val late = UnifiedPanelController(environment, contents, history, recents) { permit }
        late.show(PanelTab.SYMBOL)
        late.opened(actions)
        requireNotNull(arrive).invoke()
        late.onTabSelected(contents.categories(PanelTab.SYMBOL).indexOf("甲包"))
        val shown = late.view as UnifiedPanelView
        late.opened(actions)
        installed = listOf(long, pack("b", "龟包", listOf("→")))
        shown.picker.page = 1

        requireNotNull(arrive).invoke()

        assertTrue(texts(shown).any { it.text.toString() == "龟包" })
        assertEquals(1, shown.picker.page)
    }
}
