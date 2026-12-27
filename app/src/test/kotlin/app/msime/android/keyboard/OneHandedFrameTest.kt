/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class OneHandedFrameTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val chosen = mutableListOf<OneHanded>()
    private val content = View(context)
    private val frame = OneHandedFrame(context).apply {
        addView(content, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, 236))
        onChange = chosen::add
    }

    private fun place(mode: OneHanded) {
        frame.mode = mode
        frame.measure(
            MeasureSpec.makeMeasureSpec(411, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        )
        frame.layout(0, 0, frame.measuredWidth, frame.measuredHeight)
    }

    private val buttons get() = (frame.getChildAt(0) as android.view.ViewGroup).let { bar ->
        (0 until bar.childCount).map(bar::getChildAt)
    }

    @Test
    fun offLooksExactlyLikeThePlainKeyboard() {
        place(OneHanded.OFF)
        assertEquals(listOf(0, 411, 236), listOf(content.left, content.width, frame.height))
        assertEquals(View.GONE, frame.getChildAt(0).visibility)
    }

    @Test
    fun oneHandedNarrowsTheContentAndFillsTheRest() {
        place(OneHanded.RIGHT)
        assertEquals(listOf(62, 349, 236), listOf(content.left, content.width, frame.height))
        assertEquals(listOf(0, 62), frame.getChildAt(0).let { listOf(it.left, it.width) })
        place(OneHanded.LEFT)
        assertEquals(listOf(0, 349), listOf(content.left, content.width))
        assertEquals(349, frame.getChildAt(0).left)
    }

    @Test
    fun theSideButtonsSwitchSidesAndExit() {
        place(OneHanded.RIGHT)
        buttons.forEach { it.performClick() }
        assertEquals(listOf(OneHanded.LEFT, OneHanded.OFF), chosen)
        assertEquals(listOf(true, true), buttons.map { it.width >= 48 && it.height >= 48 })
    }

    @Test
    fun touchesOnTheSideBarDoNotFallThrough() {
        place(OneHanded.RIGHT)
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 5f, 5f, 0)
        assertEquals(true, frame.dispatchTouchEvent(down))
        down.recycle()
    }
}
