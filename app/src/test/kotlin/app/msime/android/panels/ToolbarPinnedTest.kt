/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class ToolbarPinnedTest {
    private val context = RuntimeEnvironment.getApplication().apply { setTheme(R.style.Theme_Msime) }
    private val toolbar = ToolbarView(context)
    private val pinned = ImageButton(context)

    private fun show(vararg tools: ToolbarTool) = toolbar.show(tools.toList(), Color.BLACK, ToolStates())

    private fun buttons(): List<View> {
        toolbar.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY)
        )
        toolbar.layout(0, 0, 411, 48)
        fun all(view: View): List<View> {
            val group = view as? ViewGroup ?: return listOf(view)
            return listOf(view) + (0 until group.childCount).flatMap { all(group.getChildAt(it)) }
        }
        return all(toolbar).filterIsInstance<ImageButton>()
    }

    @Test
    fun thePinnedButtonFollowsTheToolsAheadOfTheFold() {
        show(ToolbarTool.SETTINGS)
        toolbar.pin(pinned)
        show(ToolbarTool.EMOJI, ToolbarTool.WIDTH)
        val shown = buttons()
        assertEquals(5, shown.size)
        assertEquals(pinned, shown[3])
        assertEquals(context.getString(R.string.tool_hide), shown.last().contentDescription)
    }

    @Test
    fun unpinningLeavesTheToolsWhereTheyWere() {
        show(ToolbarTool.SETTINGS, ToolbarTool.EMOJI)
        val alone = buttons().map { it.left to it.right }
        toolbar.pin(pinned)
        toolbar.pin(null)
        show(ToolbarTool.SETTINGS, ToolbarTool.EMOJI)
        assertEquals(alone, buttons().map { it.left to it.right })
    }

    @Test
    fun pinningAgainReplacesTheEarlierButton() {
        show()
        val earlier = ImageButton(context)
        toolbar.pin(earlier)
        toolbar.pin(pinned)
        val shown = buttons()
        assertEquals(3, shown.size)
        assertEquals(pinned, shown[1])
    }
}
