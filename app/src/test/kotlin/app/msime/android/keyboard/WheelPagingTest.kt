/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import app.msime.android.core.MsimeEngine
import app.msime.android.core.parseCandidates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val DOWN = -1f
private const val UP = 1f

private fun candidates(count: Int): List<MsimeEngine.Candidate> =
    parseCandidates((0 until count).flatMap { listOf("词$it", "ci", "quanpin", "2", "0") }.toTypedArray())

private fun View.scroll(amount: Float, at: Long = 0) {
    val pointer = MotionEvent.PointerProperties().apply { id = 0 }
    val coords = MotionEvent.PointerCoords().apply {
        x = 20f
        y = 20f
        setAxisValue(MotionEvent.AXIS_VSCROLL, amount)
    }
    val event = MotionEvent.obtain(
        0, at, MotionEvent.ACTION_SCROLL, 1, arrayOf(pointer), arrayOf(coords),
        0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0
    )
    dispatchGenericMotionEvent(event)
    event.recycle()
}

private fun View.drawn(width: Int, height: Int) {
    measure(
        View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
    )
    layout(0, 0, measuredWidth, measuredHeight)
    draw(Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)))
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class WheelPagingTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private var turns = 0

    private fun strip(count: Int = 40) = CandidateView(context).apply {
        onPageChanged = { turns++ }
        setCandidates("ni", candidates(count))
        drawn(411, 52)
    }

    private fun grid(count: Int = 50) = ExpandedCandidateView(context).apply {
        onPageChanged = { turns++ }
        setCandidates(candidates(count))
        drawn(411, 264)
    }

    @Test
    fun oneNotchTurnsTheStripOnePage() {
        val view = strip()
        view.scroll(DOWN)
        assertEquals(1, view.page)
        view.scroll(DOWN)
        assertEquals(2, view.page)
        view.scroll(UP)
        assertEquals(1, view.page)
        assertEquals(3, turns)
    }

    @Test
    fun aFastEventStillTurnsOnePage() {
        val view = strip()
        view.scroll(5 * DOWN)
        assertEquals(1, view.page)
    }

    @Test
    fun smallScrollsAddUpToOnePageForEachSwipe() {
        val view = strip()
        repeat(3) { view.scroll(DOWN / 4, at = it * 10L) }
        assertEquals(0, view.page)
        view.scroll(DOWN / 4, at = 30)
        assertEquals(1, view.page)
        repeat(20) { view.scroll(DOWN / 4, at = 40 + it * 10L) }
        assertEquals(1, view.page)
        repeat(4) { view.scroll(DOWN / 4, at = 1000 + it * 10L) }
        assertEquals(2, view.page)
    }

    @Test
    fun turningBackForgetsWhatWasScrolledForward() {
        val view = strip()
        view.scroll(DOWN)
        repeat(3) { view.scroll(DOWN / 4, at = 500 + it * 10L) }
        repeat(3) { view.scroll(UP / 4, at = 530 + it * 10L) }
        assertEquals(1, view.page)
        view.scroll(UP / 4, at = 560)
        assertEquals(0, view.page)
    }

    @Test
    fun theEndsOfTheStripDoNotMove() {
        val view = strip(2)
        view.scroll(UP)
        view.scroll(DOWN)
        assertEquals(0, view.page)
        assertEquals(0, turns)
        val empty = strip(0)
        empty.scroll(DOWN)
        assertEquals(0, empty.page)
        assertEquals(0, turns)
    }

    @Test
    fun theWheelTurnsTheExpandedGrid() {
        val view = grid()
        view.scroll(UP)
        assertEquals(0, view.currentPage)
        repeat(3) { view.scroll(DOWN) }
        assertEquals(2, view.currentPage)
        view.scroll(UP)
        assertEquals(1, view.currentPage)
        assertEquals(3, turns)
    }

    @Test
    fun theSwipePagingSwitchAlsoStopsTheWheel() {
        val view = strip().apply { style = CandidateStyle(swipePaging = false) }
        val open = grid().apply { style = CandidateStyle(swipePaging = false) }
        view.scroll(DOWN)
        open.scroll(DOWN)
        assertEquals(0, view.page)
        assertEquals(0, open.currentPage)
        assertFalse(turns > 0)
    }
}
