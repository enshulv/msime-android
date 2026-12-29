/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.graphics.Color
import android.view.View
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

    private fun edges(): List<Pair<Int, Int>> {
        toolbar.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(40, View.MeasureSpec.EXACTLY)
        )
        toolbar.layout(0, 0, 411, 40)
        return (0 until toolbar.childCount).map(toolbar::getChildAt)
            .map { it.left to it.right }
    }

    @Test
    fun thePinnedButtonStaysRightmostWhateverToolsAreShown() {
        show(ToolbarTool.SETTINGS)
        toolbar.pin(pinned)
        show(ToolbarTool.HIDE, ToolbarTool.WIDTH)
        assertEquals(pinned, toolbar.getChildAt(toolbar.childCount - 1))
        assertEquals(4, toolbar.childCount)
        assertEquals(411, edges().last().second)
    }

    @Test
    fun unpinningLeavesTheToolsWhereTheyWere() {
        show(ToolbarTool.SETTINGS, ToolbarTool.EMOJI)
        val alone = edges()
        toolbar.pin(pinned)
        toolbar.pin(null)
        show(ToolbarTool.SETTINGS, ToolbarTool.EMOJI)
        assertEquals(alone, edges())
    }

    @Test
    fun pinningAgainReplacesTheEarlierButton() {
        show()
        toolbar.pin(ImageButton(context))
        toolbar.pin(pinned)
        assertEquals(2, toolbar.childCount)
        assertEquals(pinned, toolbar.getChildAt(1))
    }
}
