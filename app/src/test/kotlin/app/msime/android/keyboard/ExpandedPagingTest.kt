/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class ExpandedPagingTest {
    private fun grid(count: Int) = ExpandedCandidateView(
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)
    ).also {
        it.setColumns(4)
        it.setCandidates(List(count) { index -> MsimeEngine.Candidate("c$index", "", "test", index) })
        it.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(264, View.MeasureSpec.EXACTLY)
        )
        it.layout(0, 0, 411, 264)
    }

    private fun ExpandedCandidateView.drawn(): List<String> {
        val texts = mutableListOf<String>()
        draw(
            object : Canvas() {
                override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                    texts.add(text)
                }
            }
        )
        return texts
    }

    private fun ExpandedCandidateView.swipe(fromY: Float, toY: Float) {
        drawn()
        val now = SystemClock.uptimeMillis()
        for ((action, y) in listOf(
            MotionEvent.ACTION_DOWN to fromY,
            MotionEvent.ACTION_MOVE to toY,
            MotionEvent.ACTION_UP to toY
        )) {
            val event = MotionEvent.obtain(now, now, action, 200f, y, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun aSinglePageHasNoPageNumber() {
        assertTrue(grid(5).drawn().none { "/" in it })
    }

    @Test
    fun swipingUpAndDownTurnsThePage() {
        val grid = grid(45)
        assertTrue("1 / 3" in grid.drawn())

        grid.swipe(220f, 80f)
        assertTrue("2 / 3" in grid.drawn())

        grid.swipe(80f, 220f)
        assertTrue("1 / 3" in grid.drawn())

        grid.swipe(80f, 220f)
        assertEquals(true, "1 / 3" in grid.drawn())
    }
}
