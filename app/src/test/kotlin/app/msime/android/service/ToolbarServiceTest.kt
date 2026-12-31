/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.OneHanded
import app.msime.android.keyboard.OneHandedFrame
import app.msime.android.panels.ToolbarView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolbarServiceTest {
    private fun ServiceHarness.root(): View = rootView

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

    private fun ServiceHarness.button(name: String): View = toolbar().all().first {
        it.contentDescription?.toString()?.substringBefore('，') ==
            name
    }

    private fun ServiceHarness.buttons(): List<String> =
        toolbar().all().mapNotNull { it.contentDescription?.toString() }

    @Test
    fun theShippedToolbarStartsWithEmojiAndEndsWithMoreAndTheMicrophone() {
        val shipped = listOf("表情", "设置", "翻译", "皮肤", "剪贴板", "功能菜单", "语音输入")
        assertEquals(shipped, ServiceHarness().buttons())
    }

    @Test
    fun thePhrasesButtonOpensThePhrases() {
        val harness = ServiceHarness()
        settingsPreferences().edit().putString("android.toolbar_order", "phrases").commit()
        harness.restart()
        harness.layOut()
        harness.button("常用语").performClick()
        val shown = harness.root().all().filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(shown.toString(), "还没有常用语" in shown)
    }

    @Test
    fun theStoredToolbarIsShownAfterRestartingTheField() {
        val harness = ServiceHarness()
        settingsPreferences().edit().putString("android.toolbar_order", "hide,width").commit()
        harness.restart()
        assertEquals(listOf("表情", "收起键盘", "全半角，半角", "功能菜单", "语音输入"), harness.buttons())
    }

    @Test
    fun theOneHandedButtonNarrowsTheKeyboardAndAgainRestoresIt() {
        settingsPreferences().edit().putString("android.toolbar_order", "one_handed").commit()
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
    fun theOneHandedButtonWorksWhileTheFunctionMenuIsOpen() {
        settingsPreferences().edit().putString("android.toolbar_order", "one_handed").commit()
        val harness = ServiceHarness()
        harness.layOut()
        harness.openMenuPanel()
        harness.layOut()
        harness.button("单手模式").performClick()
        harness.layOut()
        assertEquals(349, harness.menuPanel.width)
        harness.button("单手模式").performClick()
        harness.layOut()
        assertEquals(411, harness.menuPanel.width)
    }

    @Test
    fun theTopRowFollowsTheHeightSetting() {
        settingsPreferences().edit().putInt("android.candidate_bar_height", 150).commit()
        val harness = ServiceHarness()
        harness.layOut()
        assertEquals(100, harness.root().findViewById<View>(R.id.top_area).height)
        harness.type("ni")
        harness.layOut()
        assertEquals(78, harness.root().findViewById<View>(R.id.top_strip).height)
        assertEquals(100, harness.root().findViewById<View>(R.id.top_area).height)
    }

    @Test
    fun longPressingTheToolbarOpensAnEditorAsTallAsTheKeyboardAndBackClosesIt() {
        val harness = ServiceHarness()
        harness.layOut()
        val height = harness.root().height
        harness.button("剪贴板").performLongClick()
        harness.layOut()
        val editor: View = harness.root().findViewById(R.id.toolbar_editor)
        assertEquals(View.VISIBLE, editor.visibility)
        assertEquals(height, harness.root().height)
        harness.service.onKeyDown(KeyEvent.KEYCODE_BACK, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
        assertEquals(View.GONE, editor.visibility)
    }

    @Test
    fun editingTheToolbarWhileComposingSaysWhyItStaysClosed() {
        val harness = ServiceHarness()
        harness.type("ni")
        harness.layOut()
        harness.button("剪贴板").performLongClick()
        assertEquals(View.GONE, harness.root().findViewById<View>(R.id.toolbar_editor).visibility)
        assertEquals("先上屏或清掉正在输入的内容，再编辑工具栏", ShadowToast.getTextOfLatestToast())
    }
}
