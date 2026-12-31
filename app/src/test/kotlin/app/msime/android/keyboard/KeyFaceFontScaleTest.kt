/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class KeyFaceFontScaleTest {
    private fun sizes(fontScale: Float): Map<String, Float> {
        RuntimeEnvironment.setFontScale(fontScale)
        val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
        val view = KeyboardView(context)
        view.setLayout(KeyboardLayout.QWERTY)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val drawn = HashMap<String, Float>()
        view.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    drawn[text] = paint.textSize
                }
            }
        )
        return drawn
    }

    @Test
    fun theFullStopIsAsSmallAsTheCommaUnderTheFace() {
        assertEquals(listOf(18f, 18f), listOf("。", "，").map(sizes(1f)::getValue))
    }

    @Test
    fun keyFacesStopGrowingBeforeTheyFillTheKey() {
        assertEquals(26f, sizes(1f).getValue("w"), 0.1f)
        assertEquals(28.6f, sizes(1.3f).getValue("w"), 0.1f)
        assertEquals(28.6f, sizes(2f).getValue("w"), 0.1f)
    }
}
