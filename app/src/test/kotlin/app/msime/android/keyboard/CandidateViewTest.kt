/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import app.msime.android.core.MsimeEngine
import app.msime.android.core.parseCandidates
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h800dp-mdpi")
class CandidateViewTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val selected = mutableListOf<Int>()

    private fun strip(height: Int?): CandidateView {
        val view = CandidateView(context)
        view.setListener(object : CandidateView.Listener {
            override fun onCandidateSelected(indexInAll: Int) {
                selected.add(indexInAll)
            }

            override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) = Unit

            override fun onExpand() = Unit
        })
        view.setCandidates("ni", candidates(20))
        val spec = height?.let { View.MeasureSpec.makeMeasureSpec(it, View.MeasureSpec.EXACTLY) }
            ?: View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY), spec)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        view.draw(Canvas(Bitmap.createBitmap(411, 200, Bitmap.Config.ARGB_8888)))
        return view
    }

    private fun candidates(count: Int): List<MsimeEngine.Candidate> =
        parseCandidates((0 until count).flatMap { listOf("词$it", "ci", "quanpin", "2") }.toTypedArray())

    private fun CandidateView.stroke(fromX: Float, toX: Float, y: Float) {
        listOf(MotionEvent.ACTION_DOWN to fromX, MotionEvent.ACTION_UP to toX).forEach { (action, x) ->
            val event = MotionEvent.obtain(0, 0, action, x, y, 0)
            onTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun theLeftEdgeOfTheFirstCandidateSelectsItWhenThereIsNoPreviousPage() {
        val view = strip(null)
        view.stroke(10f, 10f, 26f)
        assertEquals(listOf(0), selected)
    }
}
