/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.graphics.Canvas
import android.graphics.Paint
import android.view.ContextThemeWrapper
import android.view.View
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowPaint

@Implements(Paint::class)
class FullWidthAdvances : ShadowPaint() {
    @RealObject
    private lateinit var paint: Paint

    @Implementation
    override fun measureText(text: String): Float = text.length * paint.textSize
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi", shadows = [FullWidthAdvances::class])
class SymbolPairSizeTest {
    @Test
    fun aPairFillsItsCellInsteadOfShrinkingToTheSizeOfAName() {
        val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)
        val panel = UnifiedPanelView(context) {}
        panel.select(PanelTab.SYMBOL)
        panel.showGrid(listOf("常用"), 0, listOf("+", "（）", "……", "千克"))
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(313, View.MeasureSpec.EXACTLY)
        )
        panel.layout(0, 0, 411, 313)
        val sizes = HashMap<String, Float>()
        panel.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    sizes[text] = paint.textSize
                }
            }
        )

        assertEquals(listOf(24f, 23.6875f, 23.6875f, 15f), listOf("+", "（）", "……", "千克").map { sizes.getValue(it) })
    }
}
