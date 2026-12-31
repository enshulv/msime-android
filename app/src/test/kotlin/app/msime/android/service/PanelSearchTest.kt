/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.data.GlyphFilter
import app.msime.android.data.RecentItems
import app.msime.android.ime.Surface
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.panels.PanelTab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class PanelSearchTest {
    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    private fun ServiceHarness.search() = unified.search!!

    private fun ServiceHarness.tap(action: KeyAction, gesture: Int = KeyboardLayouts.ACTION_TAP) =
        search().onKey(KeyboardLayouts.Key("", action), gesture)

    private fun ServiceHarness.spell(word: String) = word.forEach { tap(KeyAction.Letter(it)) }

    private fun ServiceHarness.open(tab: PanelTab): ServiceHarness {
        press(KeyAction.Symbols)
        unified.show(tab)
        unified.onSearch()
        return this
    }

    private fun ServiceHarness.shown() = search().page.items.map { it.text }

    private fun texts(root: View): List<TextView> = when {
        root.visibility != View.VISIBLE -> emptyList()
        root is TextView -> listOf(root)
        root is ViewGroup -> (0 until root.childCount).flatMap { texts(root.getChildAt(it)) }
        else -> emptyList()
    }

    private fun ServiceHarness.press(label: String) = generateSequence(
        texts(search().view).first { it.text.toString() == label } as View?
    ) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()

    private fun ServiceHarness.searching() = service.panelHost.surface == Surface.Custom(search())

    @Test
    fun theSearchOpensOverTheKeyboardWithWordsToTap() {
        val harness = ServiceHarness().open(PanelTab.SYMBOL)

        val words = texts(harness.search().view).map { it.text.toString() }
        assertTrue(words.toString(), "拼音、名称，或照样子打 1/2" in words)
        assertTrue(words.toString(), "箭头" in words)
        harness.press("箭头")

        assertEquals("箭头", harness.search().typed)
        assertEquals("→" to "右箭头", harness.search().page.items.first().let { it.text to it.name })
    }

    @Test
    fun theFieldStandsOnTopOfTheKeyboardInsteadOfCoveringIt() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        val panel = harness.unified.view.parent as View
        val before = panel.layoutParams.height
        harness.unified.onSearch()

        assertTrue(panel.layoutParams.height > before)
    }

    @Test
    fun whatWasUsedLastComesFirstWithItsName() {
        val harness = ServiceHarness().open(PanelTab.EMOJI)
        harness.spell("fengye")
        harness.tap(KeyAction.Space)
        harness.tap(KeyAction.Shift)
        harness.search().onClear()

        assertEquals("🍁" to "枫叶", harness.search().page.items.first().let { it.text to it.name })
        harness.search().onNextScope()
        assertFalse("🍁" in harness.shown())
    }

    @Test
    fun slidingAlongTheSpaceBarTypesNothing() {
        val harness = ServiceHarness().open(PanelTab.EMOJI)
        harness.spell("fengye")
        harness.tap(KeyAction.Space, KeyboardLayouts.ACTION_SWIPE_LEFT)
        harness.tap(KeyAction.Space, KeyboardLayouts.ACTION_SWIPE_RIGHT)
        assertEquals(emptyList<String>(), harness.committed)

        harness.tap(KeyAction.Space)
        assertEquals(listOf("🍁"), harness.committed)
    }

    @Test
    fun theEllipsisIsFoundByItsUsualSpelling() {
        val harness = ServiceHarness().open(PanelTab.SYMBOL)
        for (spelling in listOf("shenglue", "shenglve")) {
            harness.search().onClear()
            harness.spell(spelling)
            assertTrue(spelling, "…" in harness.shown())
        }
    }

    @Test
    fun symbolsAreFoundByDrawingThem() {
        val harness = ServiceHarness().open(PanelTab.SYMBOL)
        harness.tap(KeyAction.NumberPage)
        harness.tap(KeyAction.Literal("1"))
        harness.tap(KeyAction.Literal("/"))
        harness.tap(KeyAction.Literal("2"))
        assertEquals("½", harness.shown().first())
        assertTrue("⅓" in harness.search().page.akin.map { it.text })

        harness.search().onClear()
        harness.tap(KeyAction.Punctuation('-'))
        harness.tap(KeyAction.Literal(">"))
        harness.tap(KeyAction.Enter)
        assertEquals(listOf("→"), harness.committed)
    }

    @Test
    fun aWordFindsOnlyItsOwnKindAndTheScopeKeyMovesOn() {
        val harness = ServiceHarness().open(PanelTab.EMOJI)
        harness.spell("xiaolian")
        assertEquals("😀", harness.shown().first())

        harness.open(PanelTab.SYMBOL).spell("jiantou")
        assertTrue("→" in harness.shown())
        assertFalse("😀" in harness.shown())

        harness.press("符号")
        assertEquals(PanelTab.EMOJI, harness.search().tab)
        assertEquals("jiantou", harness.search().typed)
    }

    @Test
    fun aKindWithoutTheWordPointsAtTheOneThatHasIt() {
        val harness = ServiceHarness().open(PanelTab.KAOMOJI)
        harness.spell("fengye")
        assertEquals("颜文字里没有", harness.search().page.message)
        val elsewhere = harness.search().page.shortcuts.single()
        assertTrue(elsewhere.label, elsewhere.label.startsWith("表情里有 🍁"))
        harness.press(elsewhere.label)

        assertEquals(PanelTab.EMOJI, harness.search().tab)
        assertEquals("🍁", harness.shown().first())
    }

    @Test
    fun oneAfterAnotherGoesInAndTheSearchStays() {
        for (tab in listOf(PanelTab.EMOJI to "xiao", PanelTab.SYMBOL to "jiantou")) {
            val harness = ServiceHarness().open(tab.first)
            harness.spell(tab.second)
            harness.tap(KeyAction.Space)
            harness.press(harness.shown()[1])

            assertEquals(harness.shown().take(2), harness.committed)
            assertTrue(harness.searching())
        }
    }

    @Test
    fun aLockedSymbolPageIsStillLockedAfterTheSearch() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        harness.unified.onToggleLock()
        harness.unified.onSearch()
        harness.search().onBack()
        harness.unified.onItemTap(0, "→")

        assertEquals(Surface.Custom(harness.unified), harness.service.panelHost.surface)
    }

    @Test
    fun deleteTakesOneLetterThenGoesBackToThePanel() {
        val harness = ServiceHarness().open(PanelTab.KAOMOJI)
        harness.spell("ku")
        harness.tap(KeyAction.Delete)
        assertEquals("k", harness.search().typed)
        harness.tap(KeyAction.Delete)
        assertEquals("", harness.search().typed)
        assertEquals(emptyList<String>(), harness.edits)

        harness.tap(KeyAction.Delete)
        assertEquals(Surface.Custom(harness.unified), harness.service.panelHost.surface)
        assertEquals("颜文字", texts(harness.unified.view).first { it.isSelected }.text.toString())
    }

    @Test
    fun aHeldDeleteStopsBeforeLeavingTheSearch() {
        val harness = ServiceHarness().open(PanelTab.EMOJI)
        harness.spell("ku")
        val delete = KeyboardLayouts.Key("", KeyAction.Delete)

        assertTrue(harness.search().onRepeat(delete))
        assertFalse(harness.search().onRepeat(delete))
        assertFalse(harness.search().onRepeat(delete))
        assertTrue(harness.searching())
    }

    @Test
    fun nothingFoundIsSaidAndPicksNothing() {
        val harness = ServiceHarness().open(PanelTab.EMOJI)
        harness.spell("qqqqq")
        harness.tap(KeyAction.Space)

        assertEquals(emptyList<String>(), harness.shown())
        assertTrue(texts(harness.search().view).any { it.text.toString() == "没有找到，换个说法试试" })
        assertEquals(emptyList<String>(), harness.committed)
    }

    @Test
    fun aHardwareKeyboardTypesIntoTheSearchAndItsHeldDeleteStaysThere() {
        val harness = ServiceHarness().open(PanelTab.EMOJI)
        fun down(code: Int, repeat: Int = 0) = harness.search().key(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, repeat))
        for (code in listOf(KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_U)) assertTrue(down(code))
        assertEquals("ku", harness.search().typed)
        for (repeat in 0..5) assertTrue(down(KeyEvent.KEYCODE_DEL, repeat))
        assertEquals("", harness.search().typed)
        assertTrue(harness.searching())
        assertEquals(emptyList<String>(), harness.edits)

        assertTrue(down(KeyEvent.KEYCODE_ESCAPE))
        assertEquals(Surface.Custom(harness.unified), harness.service.panelHost.surface)
    }

    @Test
    fun aPasswordFieldRemembersNothingFound() {
        val harness = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        harness.open(PanelTab.EMOJI).spell("xiaolian")
        harness.tap(KeyAction.Space)

        assertEquals(listOf("😀"), harness.committed)
        assertEquals(emptyList<String>(), RecentItems(application).list())
    }

    @Test
    fun recentItemsOfferNoSearch() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        assertTrue(texts(harness.unified.view).any { it.text.toString() == "搜索" })
        harness.unified.show(PanelTab.RECENT)
        assertFalse(texts(harness.unified.view).any { it.text.toString() == "搜索" })
    }
}
