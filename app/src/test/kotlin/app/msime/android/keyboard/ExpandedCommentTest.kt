/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class ExpandedCommentTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private fun drawnByTheGrid(view: ExpandedCandidateView): List<String> {
        view.setColumns(4)
        view.setCandidates(listOf(MsimeEngine.Candidate("好", "hao", "test", 0)))
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(693, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val drawn = ArrayList<String>()
        view.draw(object : Canvas(Bitmap.createBitmap(1080, 693, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                drawn.add(text)
            }
        })
        return drawn
    }

    @Test
    fun theExpandedGridHidesCommentsWhenTheyAreTurnedOff() {
        val view = ExpandedCandidateView(context)
        assertEquals(true, "hao" in drawnByTheGrid(view))
        view.refreshColors(commentShown = false)
        assertEquals(false, "hao" in drawnByTheGrid(view))
    }
}
