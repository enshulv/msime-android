/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.view.View
import app.msime.android.R
import app.msime.android.settings.SettingsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class KeyboardTightMarginTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private fun cells(h: Int, v: Int, layout: KeyboardLayout = KeyboardLayout.QWERTY): List<List<RectF>> {
        SettingsStore(context).setInt("key_h_margin", h)
        SettingsStore(context).setInt("key_v_margin", v)
        val view = KeyboardView(context)
        view.setLayout(layout)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val field = KeyboardView::class.java.getDeclaredField("keyRects").also { it.isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        return (field.get(view) as List<List<RectF>>).map { row -> row.map(::RectF) }
    }

    private val density get() = context.resources.displayMetrics.density

    private fun columnGap(cells: List<List<RectF>>) = cells[0][1].left - cells[0][0].right

    private fun rowGap(cells: List<List<RectF>>) = cells[1][0].top - cells[0][0].bottom

    @Test
    fun aNegativeMarginNarrowsTheGapsAndGrowsTheKeys() {
        val usual = cells(0, 0)
        val tight = cells(-2, -3)
        assertEquals(columnGap(usual) - 4 * density, columnGap(tight), 0.01f)
        assertEquals(rowGap(usual) - 6 * density, rowGap(tight), 0.01f)
        assertTrue(tight[0][0].width() > usual[0][0].width())
        assertTrue(tight[0][0].height() > usual[0][0].height())
        assertEquals(usual[0][0].top, tight[0][0].top, 0.01f)
    }

    @Test
    fun keysNeverOverlapOnAnyLayout() {
        for (layout in listOf(KeyboardLayout.QWERTY, KeyboardLayout.JIS, KeyboardLayout.NUMBER_PAGE)) {
            val tight = cells(-2, -3, layout)
            assertTrue(columnGap(tight) >= density - 0.01f)
            assertTrue(rowGap(tight) >= density - 0.01f)
        }
    }

    @Test
    fun aPositiveMarginLeavesTheCellsWhereTheyWere() {
        assertEquals(cells(0, 0).toString(), cells(4, 4).toString())
    }
}
