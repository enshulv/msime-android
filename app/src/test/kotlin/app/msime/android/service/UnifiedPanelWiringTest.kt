/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.data.RecentItems
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.panels.PanelTab
import app.msime.android.panels.UnifiedPanelView
import app.msime.android.settings.SettingsActivity
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class UnifiedPanelWiringTest {
    private val recents get() = RecentItems(application).list()

    private fun texts(root: View): List<TextView> = when {
        root.visibility != View.VISIBLE -> emptyList()
        root is TextView -> listOf(root)
        root is ViewGroup -> (0 until root.childCount).flatMap { texts(root.getChildAt(it)) }
        else -> emptyList()
    }

    private fun ServiceHarness.panel() = unified.view as UnifiedPanelView

    private fun ServiceHarness.areaShown() = (panel().parent as View).visibility

    private fun ServiceHarness.shownTab() = texts(panel()).first { it.isSelected }.text.toString()

    private fun ServiceHarness.holdKey(action: KeyAction) = press(action, KeyboardLayouts.ACTION_LONG_PRESS)

    @Test
    fun theSymbolKeyOpensThePanelOnSymbolsAndCommitsWhatIsTapped() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        assertEquals("符号", harness.shownTab())
        assertEquals(View.VISIBLE, harness.areaShown())
        harness.unified.onItemTap(0, "。")
        assertEquals(listOf("。"), harness.committed)
        assertEquals(listOf("。"), recents)
        assertEquals(View.VISIBLE, harness.areaShown())
    }

    @Test
    fun holdingEnterSwitchesAnOpenPanelToEmoji() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        harness.holdKey(KeyAction.Enter)
        assertEquals("表情", harness.shownTab())
    }

    @Test
    fun aPasswordFieldRecordsNoRecentItem() {
        val harness = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        harness.press(KeyAction.Symbols)
        harness.unified.onItemTap(0, "。")
        assertEquals(listOf("。"), harness.committed)
        assertEquals(emptyList<String>(), recents)
    }

    @Test
    fun aPanelTapWhileComposingCommitsTheCompositionFirst() {
        val harness = ServiceHarness()
        harness.type("ni")
        harness.press(KeyAction.Symbols)
        harness.unified.onItemTap(0, "。")
        assertEquals(listOf("你。"), harness.committed)
    }

    @Test
    fun theDeleteKeyOfThePanelEditsTheCompositionThenTheEditor() {
        val harness = ServiceHarness()
        harness.type("n")
        harness.press(KeyAction.Symbols)
        harness.unified.onBackspace()
        assertEquals(false, harness.engine.composing())
        harness.unified.onBackspace()
        assertEquals(true, "key ${KeyEvent.KEYCODE_DEL}" in harness.edits)
    }

    @Test
    fun aClipboardEntryIsPastedAndTheKeyboardComesBack() {
        val harness = ServiceHarness()
        ClipboardHistory(application).add(permit, "copied text")
        harness.press(KeyAction.Symbols)
        harness.unified.show(PanelTab.CLIPBOARD)
        harness.unified.onEntryTap("copied text")
        assertEquals(listOf("copied text"), harness.committed)
        assertEquals(View.GONE, harness.areaShown())
    }

    @Test
    fun theOffNoticeOfTheClipboardTabOpensTheSwitch() {
        val harness = ServiceHarness()
        harness.press(KeyAction.Symbols)
        harness.unified.show(PanelTab.CLIPBOARD)

        texts(harness.panel()).single { it.text.toString() == "去打开" }.performClick()

        val opened = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(SettingsActivity::class.java.name, opened.component?.className)
        assertEquals("DATA", opened.getStringExtra(SettingsActivity.EXTRA_PAGE))
        assertEquals("utility.clipboard_history", opened.getStringExtra(SettingsActivity.EXTRA_ANCHOR))
    }
}
