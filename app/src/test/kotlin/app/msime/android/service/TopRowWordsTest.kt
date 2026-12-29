/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.TextView
import app.msime.android.R
import app.msime.android.panels.ToolDrawable
import app.msime.android.panels.ToolIcon
import app.msime.android.panels.ToolbarView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class TopRowWordsTest {
    private fun View.all(): List<View> {
        val group = this as? ViewGroup ?: return listOf(this)
        return listOf(this) + (0 until group.childCount).flatMap { group.getChildAt(it).all() }
    }

    private fun ServiceHarness.bar(width: Int): ToolbarView {
        val bar = rootView.findViewById<ToolbarView>(R.id.toolbar)
        bar.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(60, View.MeasureSpec.EXACTLY)
        )
        bar.layout(0, 0, width, 60)
        return bar
    }

    private fun ToolbarView.words() = all().filterIsInstance<ImageButton>().mapNotNull { button ->
        ((button.drawable as? ToolDrawable)?.icon as? ToolIcon.Word)?.let { context.getString(it.text) }
    }

    private fun ToolbarView.named(name: String) = all().first { it.contentDescription?.startsWith(name) == true }

    @Test
    fun anUntouchedToolbarReadsItsToolsAsWords() {
        val bar = ServiceHarness().bar(411)

        assertEquals(listOf("剪贴板", "表情", "常用语", "简体", "语音"), bar.words())
        assertEquals(411, bar.named("收起键盘").right)
        assertTrue(bar.all().filterIsInstance<ImageButton>().all { it.height >= 48 })
    }

    @Test
    fun wordsThatDoNotFitScrollAndAreNeverSqueezed() {
        val harness = ServiceHarness()
        val bar = harness.bar(300)
        val scroller = bar.all().filterIsInstance<HorizontalScrollView>().single()

        assertTrue(scroller.getChildAt(0).width > scroller.width)
        for (button in bar.all().filterIsInstance<ImageButton>()) {
            val drawn = button.drawable
            assertTrue("${button.contentDescription}", button.width >= drawn.intrinsicWidth)
        }
    }

    @Test
    fun aToolbarThatAlreadyHidesTheKeyboardGetsNoSecondFold() {
        settingsPreferences().edit().putString("android.toolbar_tools", "hide,emoji").commit()

        val bar = ServiceHarness().bar(411)

        assertEquals(1, bar.all().count { it.contentDescription == "收起键盘" })
        assertEquals(listOf("收起键盘", "表情", "语音"), bar.words())
    }

    @Test
    fun thePhrasesWordOpensThePhrases() {
        val harness = ServiceHarness()

        harness.bar(411).named("常用语").performClick()

        val shown = harness.rootView.all().filterIsInstance<TextView>().map { it.text.toString() }
        assertTrue(shown.toString(), "还没有常用语" in shown)
    }
}
