/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class CandidateStripTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Drawn(val text: String, val left: Float, val right: Float)

    private class Recording(bitmap: Bitmap) : Canvas(bitmap) {
        val drawn = ArrayList<Drawn>()

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            val width = paint.measureText(text)
            val left = if (paint.textAlign == Paint.Align.CENTER) x - width / 2 else x
            drawn.add(Drawn(text, left, left + width))
        }
    }

    private val long = "这是一个非常非常长的快捷短语用来检查重叠"

    private fun candidates(vararg texts: String) =
        texts.mapIndexed { index, text -> MsimeEngine.Candidate(text, "", "test", index) }

    private fun View.sized(height: Int) {
        measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun View.record(): List<Drawn> =
        Recording(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)).also { draw(it) }.drawn

    private fun assertNoOverlap(drawn: List<Drawn>) {
        val words = drawn.filter { it.text.startsWith("这") }.sortedBy { it.left }
        assertEquals(4, words.size)
        for ((a, b) in words.zipWithNext()) {
            assertTrue("${a.text} runs into its neighbour: ${a.right} > ${b.left}", a.right <= b.left)
        }
        assertTrue(words.first().left >= 0f && words.last().right <= 1080f)
    }

    @Test
    fun longCandidatesStayInTheirOwnCells() {
        val view = CandidateView(context)
        view.sized(137)
        view.setCandidates("zz", candidates(long, long, long, long))
        assertNoOverlap(view.record())
    }

    @Test
    fun longCandidatesStayInTheirOwnCellsWhenExpanded() {
        val view = ExpandedCandidateView(context)
        view.setColumns(4)
        view.setCandidates(candidates(long, long, long, long))
        view.sized(693)
        assertNoOverlap(view.record())
    }

    @Test
    fun theLeftEdgeOfTheFirstCandidateSelectsItOnTheFirstPage() {
        val view = CandidateView(context)
        val picked = ArrayList<Int>()
        view.setListener(object : CandidateView.Listener {
            override fun onCandidateSelected(indexInAll: Int) {
                picked.add(indexInAll)
            }

            override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) = Unit

            override fun onExpand() = Unit
        })
        view.sized(137)
        view.setCandidates("ni", candidates("你", "呢", "泥"))
        view.record()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, 5f, 70f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
        assertEquals(listOf(0), picked)
    }
}
