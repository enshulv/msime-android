/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import app.msime.android.core.PanelView
import app.msime.android.panels.UnifiedPanelView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class SymbolGridOrderTest {
    private val application = RuntimeEnvironment.getApplication()

    private val picked = mutableListOf<String>()

    private fun picker(root: View): PanelView? = when {
        root is PanelView -> root
        root is ViewGroup -> (0 until root.childCount).firstNotNullOfOrNull { picker(root.getChildAt(it)) }
        else -> null
    }

    private fun touch(view: View, x: Float, y: Float) {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, x, y, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun theMostUsedMarksSitOnTheLowestRowOfTheFirstPage() {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        val view = UnifiedPanelView(activity) {}
        view.picker.setListener(object : PanelView.Listener {
            override fun onItemTap(index: Int, text: String) {
                picked.add(text)
            }

            override fun onItemLongPress(index: Int, text: String) {}
            override fun onClose() {}
            override fun onTabSelected(index: Int) {}
            override fun onBackspace() {}
            override fun onBackToKeyboard() {}
        })
        val contents = PanelContents(
            object : PickerTables {
                override fun emojiCategories() = emptyList<String>()
                override fun emoji(category: Int) = emptyList<String>()
                override fun kaomoji() = emptyList<String>()
                override fun symbolGroups() = emptyList<String>()
                override fun symbols(group: Int) = emptyList<String>()
            },
            app.msime.android.data.RecentItems(application),
            common = CommonSymbols("常用", { true })
        ) { true }
        view.showGrid(listOf("常用"), 0, contents.items(app.msime.android.panels.PanelTab.SYMBOL, 0), true)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(291, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 411, 291)
        val panel = picker(view)!!
        val grid = (0 until panel.childCount).map { panel.getChildAt(it) }.first { it !is ViewGroup && it.height > 60 }
        view.draw(
            android.graphics.Canvas(
                android.graphics.Bitmap.createBitmap(411, 291, android.graphics.Bitmap.Config.ARGB_8888)
            )
        )

        touch(grid, 25f, grid.height - 25f)

        assertEquals(listOf("，"), picked)
    }
}
