/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.graphics.Color
import android.view.View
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

    @Test
    fun theHideButtonStaysAtTheRightEdgeWhateverToolsAreShown() {
        for (tools in listOf(emptyList(), listOf(ToolbarTool.SETTINGS), listOf(ToolbarTool.SKIN, ToolbarTool.WIDTH))) {
            toolbar.show(tools, Color.BLACK, ToolStates())
            toolbar.measure(
                View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(40, View.MeasureSpec.EXACTLY)
            )
            toolbar.layout(0, 0, 411, 40)
            val last = toolbar.getChildAt(toolbar.childCount - 1)
            assertEquals(tools.size + 3, toolbar.childCount)
            assertEquals("收起键盘" to 411, last.contentDescription to last.right)
        }
    }
}
