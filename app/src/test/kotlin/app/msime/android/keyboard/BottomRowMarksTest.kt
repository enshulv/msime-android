/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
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
import org.robolectric.shadows.ShadowPaint

@Implements(Paint::class)
class InkInTheLowerLeft : ShadowPaint() {
    @Implementation
    fun getTextBounds(text: String, start: Int, end: Int, bounds: Rect) = bounds.set(2, -12, 14, 2)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-xxhdpi", shadows = [InkInTheLowerLeft::class])
class BottomRowMarksTest {
    private class Drawn(y: Float, paint: Paint) {
        val middle = y + (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f
    }

    private val density = RuntimeEnvironment.getApplication().resources.displayMetrics.density

    private fun drawn(): Map<String, Drawn> {
        val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
        val view = KeyboardView(context)
        view.setLayout(KeyboardLayout.QWERTY)
        view.measure(
            View.MeasureSpec.makeMeasureSpec((411 * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val found = HashMap<String, Drawn>()
        view.draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    found[text] = Drawn(y, paint)
                }
            }
        )
        return found
    }

    @Test
    fun theFullStopSitsOnTheTextBaselineOfItsRow() {
        val faces = drawn()

        assertEquals(faces.getValue("?123").middle, faces.getValue("。").middle, 0.01f)
    }

    @Test
    fun theCommaUnderTheFaceKeepsItsPlaceInTheTextBox() {
        val faces = drawn()

        assertEquals(faces.getValue("?123").middle + 7.5f * density, faces.getValue("，").middle, 0.01f)
    }
}
