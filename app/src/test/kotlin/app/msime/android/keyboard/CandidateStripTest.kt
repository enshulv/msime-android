/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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

    @Test
    fun aGlossThatDoesNotFitBesideTheCodeIsShownWithoutIt() {
        val strip = CandidateView(context)
        fun noted(note: String): List<String> {
            strip.setCandidates("ni'hao", listOf(MsimeEngine.Candidate("你好", note, "test", 0)))
            strip.sized(170)
            return strip.record().map { it.text }
        }

        assertTrue("${noted("(RN)")}", "(RN)" in noted("(RN)"))
        assertTrue("${noted("(RN) hi")}", "(RN) hi" in noted("(RN) hi"))
        val crowded = noted("(RN) int. " + "hello ".repeat(60))
        assertTrue("$crowded", crowded.none { "(" in it } && crowded.any { it.startsWith("int") })
    }

    private val long = "这".repeat(360)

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

    private fun View.tap(x: Float) {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, x, 70f, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun CandidateView.picks(): MutableList<Int> {
        val picked = ArrayList<Int>()
        setListener(object : CandidateView.Listener {
            override fun onCandidateSelected(indexInAll: Int) {
                picked.add(indexInAll)
            }

            override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) = Unit

            override fun onExpand() = Unit
        })
        return picked
    }

    @Test
    fun longCandidatesMoveToTheNextPageInsteadOfBeingCut() {
        val view = CandidateView(context)
        val picked = view.picks()
        view.sized(137)
        view.setCandidates("zz", candidates(long, long, long, long))
        val first = view.record().filter { it.text.startsWith("这") }
        assertEquals(listOf(long, long, long), first.map { it.text })
        assertTrue(first[2].left < 1080f && first[2].right > 1080f)
        assertTrue(first[0].right <= first[1].left)
        assertEquals(2, view.pageCount)
        view.nextPage()
        view.record()
        view.numberByPage = true
        assertEquals("1", view.label(0))
        view.numberByPage = false
        view.tap(200f)
        assertEquals(listOf(2), picked)
    }

    @Test
    fun aCandidateWiderThanTheStripShowsItsEnd() {
        val view = CandidateView(context)
        view.sized(137)
        view.setCandidates("zz", candidates("头" + "中".repeat(3000) + "尾"))
        val drawn = view.record().first { it.text.startsWith("…") }
        assertTrue(drawn.text, drawn.text.endsWith("尾"))
        assertTrue(drawn.right - drawn.left <= 1080f)
    }

    @Test
    fun aListThatBecomesShorterDoesNotLeaveABlankPage() {
        val view = CandidateView(context)
        view.sized(137)
        view.setCandidates("zz", candidates(long, long, long, long))
        view.nextPage()
        view.setCandidates("z", candidates("在", "字"))
        assertEquals(0, view.page)
    }

    @Test
    fun theUnnumberedFirstItemLeavesTheFirstDigitToTheNextOne() {
        val view = CandidateView(context)
        view.sized(137)
        view.setCandidates("su", candidates("你好", "你", "泥"))
        view.unnumberedFirst = true
        assertEquals(listOf(null, null, null), (0..2).map(view::label))
        view.numberByPage = true
        assertEquals(listOf(null, "1", "2"), (0..2).map(view::label))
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

    @Test
    fun aStripWithOnlyANoticeHasNoSecondPageToAskFor() {
        val view = CandidateView(context)
        view.sized(137)
        view.setCandidates("notice", emptyList())
        view.record()
        assertEquals(0, view.pages.pageOf(0))
        view.nextPage()
        view.record()
        assertEquals(0, view.page)
    }

    @Test
    fun everyPointOfTheStripBeforeTheExpandButtonPicksACandidateAtLeast44DpWide() {
        for (texts in listOf(listOf("一", "二", "三"), listOf("一", "二", "三", "四", "五", "六", "七", "八", "九"))) {
            val view = CandidateView(context)
            val picked = view.picks()
            view.sized(137)
            view.setCandidates("zz", candidates(*texts.toTypedArray()))
            view.record()
            val end = 1080 - (68 * context.resources.displayMetrics.density).toInt()
            val widths = HashMap<Int, Int>()
            for (x in 0 until end) {
                picked.clear()
                view.tap(x.toFloat())
                assertEquals("x=$x of $texts", 1, picked.size)
                widths.merge(picked.single(), 1, Int::plus)
            }
            val least = 44 * context.resources.displayMetrics.density
            assertTrue(widths.toString(), widths.filterKeys { it < widths.size - 1 }.values.all { it >= least })
        }
    }

    private fun CandidateView.backgrounds(): List<Float> {
        val lefts = ArrayList<Float>()
        draw(object : Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)) {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                lefts.add(rect.left)
            }
        })
        return lefts
    }

    @Test
    fun onlyTheChosenCandidateHasABackground() {
        for (firstMarked in listOf(false, true)) {
            val view = CandidateView(context)
            view.sized(137)
            view.style = CandidateStyle(firstBackground = firstMarked)
            view.setCandidates("zz", candidates("一", "二", "三"))
            assertEquals(if (firstMarked) 1 else 0, view.backgrounds().size)
            view.highlight(2)
            val marked = view.backgrounds()
            assertEquals(1, marked.size)
            assertTrue(marked.single() > 250f)
        }
    }
}
