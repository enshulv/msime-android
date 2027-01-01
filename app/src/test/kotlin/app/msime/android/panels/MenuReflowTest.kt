/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import app.msime.android.R
import app.msime.android.core.MenuPanel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class MenuReflowTest {
    private val context: Context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(views(view.getChildAt(i)))
    }

    private fun assertRefits(icon: Int, wide: Int, narrow: Int) {
        val chosen = mutableListOf<Int>()
        val panel = MenuPanel(context)
        panel.setItems(List(ITEMS) { MenuPanel.Item("名字$it", "说明$it", icon, "短$it") { chosen.add(it) } })
        val grid = views(panel).filterIsInstance<GridLayout>().single()
        fun lay(width: Int): Int {
            panel.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)
            )
            panel.layout(0, 0, width, 600)
            val tiles = (0 until grid.childCount).map(grid::getChildAt)
            val reading = tiles.indices.sortedWith(compareBy({ tiles[it].top }, { tiles[it].left }))
            assertEquals("order at $width", tiles.indices.toList(), reading)
            val perRow = tiles.count { it.top == tiles[0].top }
            assertEquals("full rows at $width", grid.columnCount, perRow)
            return perRow
        }
        val before = lay(wide)
        val between = lay(narrow)
        assert(between < before) { "$between $before" }
        assertEquals(before, lay(wide))
        grid.getChildAt(ITEMS - 1).performClick()
        assertEquals(listOf(ITEMS - 1), chosen)
    }

    @Test
    fun uprightTilesMoveBetweenFiveAndFourColumns() = assertRefits(R.drawable.ic_material_settings, 411, 349)

    @Test
    @Config(qualifiers = "zh-rCN-w891dp-h411dp-land-mdpi")
    fun sidewaysTilesRefitTheirColumns() = assertRefits(R.drawable.ic_material_settings, 891, 757)

    @Test
    @Config(qualifiers = "zh-rCN-w891dp-h411dp-land-mdpi")
    fun sidewaysCardsRefitTheirColumns() = assertRefits(0, 891, 560)

    private companion object {
        const val ITEMS = 15
    }
}
