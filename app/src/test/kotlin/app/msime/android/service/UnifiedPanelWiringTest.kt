/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.content.Intent
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.data.RecentItems
import app.msime.android.dictionary.DictionaryActivity
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.panels.UnifiedPanelView
import app.msime.android.settings.SettingsStore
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

    private fun ServiceHarness.clipboard() = clips.view as ClipboardPanel

    private fun ServiceHarness.laidOut(): View {
        val width = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        rootView.measure(width, free)
        rootView.layout(0, 0, rootView.measuredWidth, rootView.measuredHeight)
        return rootView.findViewById(R.id.panel_root)
    }

    @Test
    fun aClipboardEntryIsPastedAndTheKeyboardComesBack() {
        ClipboardHistory(application).add(permit, "copied text")
        val harness = ServiceHarness()
        harness.openClipboardPanel()
        harness.clips.onCardTap("copied text")
        assertEquals(listOf("copied text"), harness.committed)
        assertEquals(View.GONE, (harness.clipboard().parent as View).visibility)
    }

    @Test
    fun theClipboardTakesTheToolbarRowWithoutChangingTheHeight() {
        val harness = ServiceHarness()
        val typing = harness.laidOut().height
        harness.openClipboardPanel()
        val opened = harness.laidOut().height
        assertEquals(typing, opened)
        assertEquals(View.GONE, harness.rootView.findViewById<View>(R.id.top_strip).visibility)
        assertEquals(opened, harness.clipboard().height)
    }

    @Test
    fun theEmojiPanelTakesTheToolbarRowWithoutChangingTheHeight() {
        val harness = ServiceHarness()
        val typing = harness.laidOut().height
        harness.press(KeyAction.Symbols)
        val opened = harness.laidOut().height
        assertEquals(typing, opened)
        assertEquals(View.GONE, harness.rootView.findViewById<View>(R.id.top_strip).visibility)
        assertEquals(opened, harness.panel().height)
    }

    @Test
    fun theToolbarRowComesBackWithTheKeyboard() {
        val harness = ServiceHarness()
        harness.openClipboardPanel()
        harness.clips.onBack()
        assertEquals(View.VISIBLE, harness.rootView.findViewById<View>(R.id.top_strip).visibility)
    }

    @Test
    fun aPasswordFieldShowsNoneOfTheHistory() {
        ClipboardHistory(application).add(permit, "copied text")
        val harness = ServiceHarness(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        harness.openClipboardPanel()
        assertEquals(emptyList<TextView>(), texts(harness.clipboard()).filter { it.text.toString() == "copied text" })
    }

    @Test
    fun theOffNoticeOfTheClipboardTurnsTheHistoryOnInPlace() {
        val harness = ServiceHarness()
        harness.openClipboardPanel()

        texts(harness.clipboard()).single { it.text.toString() == "打开" }.performClick()

        assertEquals(true, SettingsStore(RuntimeEnvironment.getApplication()).clipboardEnabled())
        assertEquals(null, shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity)
    }

    @Test
    fun addingAPhraseFromTheEmptyListOpensTheDictionaryForIt() {
        val harness = ServiceHarness()
        harness.openClipboardPanel()
        texts(harness.clipboard()).single { it.text.toString() == "常用语" }.performClick()

        texts(harness.clipboard()).single { it.text.toString() == "添加" }.performClick()

        val opened = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(DictionaryActivity::class.java.name, opened.component?.className)
        assertEquals(true, opened.getBooleanExtra(DictionaryActivity.EXTRA_ADD_PHRASE, false))
        val ownTask = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
        assertEquals(ownTask, opened.flags and ownTask)
    }
}
