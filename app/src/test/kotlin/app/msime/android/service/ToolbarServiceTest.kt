/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.core.MsimeInputService
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.OneHanded
import app.msime.android.keyboard.OneHandedFrame
import app.msime.android.panels.ToolbarView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolbarServiceTest {
    private fun ServiceHarness.root(): View = MsimeInputService::class.java.getDeclaredField("rootView")
        .also { it.isAccessible = true }
        .get(service) as View

    private fun ServiceHarness.layOut() = root().run {
        measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST)
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun ServiceHarness.restart() = service.onStartInputView(service.currentInputEditorInfo, false)

    private fun View.all(): List<View> {
        val group = this as? ViewGroup ?: return listOf(this)
        return listOf(this) + (0 until group.childCount).flatMap { group.getChildAt(it).all() }
    }

    private fun ServiceHarness.toolbar(): ToolbarView = root().findViewById(R.id.toolbar)

    private fun ServiceHarness.button(name: String): View = toolbar().all().first { it.contentDescription == name }

    private fun ServiceHarness.buttons(): List<String> =
        toolbar().all().mapNotNull { it.contentDescription?.toString() }

    @Test
    fun theShippedToolbarHasTheSameFiveButtons() {
        assertEquals(listOf("功能菜单", "设置", "简繁", "剪贴板", "表情"), ServiceHarness().buttons())
    }

    @Test
    fun theStoredToolbarIsShownAfterRestartingTheField() {
        val harness = ServiceHarness()
        settingsPreferences().edit().putString("android.toolbar_items", "hide,width").commit()
        harness.restart()
        assertEquals(listOf("功能菜单", "收起键盘", "全半角"), harness.buttons())
    }

    @Test
    fun theOneHandedButtonNarrowsTheKeyboardAndAgainRestoresIt() {
        settingsPreferences().edit().putString("android.toolbar_items", "one_handed").commit()
        val harness = ServiceHarness()
        harness.button("单手模式").performClick()
        val frame: OneHandedFrame = harness.root().findViewById(R.id.one_handed_frame)
        assertEquals(OneHanded.RIGHT, frame.mode)
        harness.layOut()
        assertEquals(349, harness.root().findViewById<View>(R.id.keyboard_view).width)
        assertEquals("right", settingsPreferences().getString("android.one_handed", null))
        harness.button("单手模式").performClick()
        assertEquals("off", settingsPreferences().getString("android.one_handed", null))
    }

    @Test
    fun theTopRowFollowsTheHeightSetting() {
        settingsPreferences().edit().putInt("android.candidate_bar_height", 150).commit()
        val harness = ServiceHarness()
        harness.layOut()
        assertEquals(78, harness.root().findViewById<View>(R.id.top_strip).height)
    }

    @Test
    fun longPressingTheToolbarOpensAnEditorAsTallAsTheKeyboardAndBackClosesIt() {
        val harness = ServiceHarness()
        harness.layOut()
        val height = harness.root().height
        harness.button("设置").performLongClick()
        harness.layOut()
        val editor: View = harness.root().findViewById(R.id.toolbar_editor)
        assertEquals(View.VISIBLE, editor.visibility)
        assertEquals(height, harness.root().height)
        harness.service.onKeyDown(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        assertEquals(View.GONE, editor.visibility)
    }

    @Test
    fun aSwipedMarkTypesOneChineseCharacterWithoutItsPartner() {
        settingsPreferences().edit().putBoolean("opt_paired_punctuation", true).commit()
        val harness = ServiceHarness()
        harness.service.onKey(
            KeyboardLayouts.Key("", "", KeyAction.Punctuation('(', pair = false), 1f, false),
            KeyboardLayouts.ACTION_TAP
        )
        assertEquals(listOf("（"), harness.committed)
    }
}
