/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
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
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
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

    private val long = "这".repeat(380)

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

    private fun View.tap(x: Float) {
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, x, 70f, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun CandidateView.picks(): List<Int> {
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
        assertEquals(listOf(long, long), first.map { it.text })
        assertTrue(first[0].right <= first[1].left)
        assertEquals(2, view.pageCount)
        view.nextPage()
        view.record()
        assertEquals("3", view.label(0))
        view.tap(200f)
        assertEquals(listOf(2), picked)
    }

    @Test
    fun shortCandidatesKeepEqualCells() {
        val view = CandidateView(context)
        view.sized(137)
        view.setCandidates("ni", candidates("你", "呢呢呢呢", "泥"))
        val words = view.record().filter { it.text.first() > '一' || it.text == "你" }
        val centres = words.map { (it.left + it.right) / 2 }
        assertEquals(centres[1] - centres[0], centres[2] - centres[1], 0.5f)
    }

    @Test
    fun aCandidateWiderThanTheStripKeepsBothEnds() {
        val view = CandidateView(context)
        view.sized(137)
        view.setCandidates("zz", candidates("头" + "中".repeat(3000) + "尾"))
        val drawn = view.record().first { it.text.startsWith("头") }
        assertTrue(drawn.text, drawn.text.endsWith("尾") && "…" in drawn.text)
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
        assertEquals(listOf(null, "1", "2"), (0..2).map(view::label))
        view.numberByPage = true
        assertEquals(listOf(null, "1", "2"), (0..2).map(view::label))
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

    private fun CandidateView.backgrounds(): List<Float> {
        val lefts = ArrayList<Float>()
        draw(object : Canvas(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)) {
            override fun drawRect(rect: RectF, paint: Paint) {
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
            assertTrue(marked.single() > 300f)
        }
    }

    private class Painted(bitmap: Bitmap) : Canvas(bitmap) {
        val lefts = ArrayList<Float>()
        val colors = HashMap<String, Int>()

        override fun drawRect(rect: RectF, paint: Paint) {
            lefts.add(rect.left)
        }

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            colors[text] = paint.color
        }
    }

    private fun View.paint(): Painted =
        Painted(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)).also { draw(it) }

    @Test
    fun theChosenTextColorFollowsTheHighlight() {
        val view = CandidateView(context)
        view.sized(137)
        view.style = CandidateStyle(textColor = 5, firstTextColor = 7)
        view.setCandidates("zz", candidates("一", "二", "三"))
        assertEquals(listOf(7, 5), listOf("一", "三").map { view.paint().colors[it] })
        view.highlight(2)
        assertEquals(listOf(5, 7), listOf("一", "三").map { view.paint().colors[it] })
    }

    @Test
    fun theExpandedGridAlsoMarksOnlyTheChosenCandidate() {
        val view = ExpandedCandidateView(context)
        view.sized(600)
        view.style = CandidateStyle(textColor = 5, firstTextColor = 7, firstBackground = true)
        view.setCandidates(candidates("一", "二", "三"))
        assertEquals(1, view.paint().lefts.size)
        view.highlight(2)
        val painted = view.paint()
        assertEquals(1, painted.lefts.size)
        assertTrue(painted.lefts.single() > 500f)
        assertEquals(listOf(5, 7), listOf("一", "三").map { painted.colors[it] })
    }

    @Test
    fun aOneCharacterCellKeepsItsMinimumWidthBesideALongWord() {
        val view = CandidateView(context)
        view.sized(137)
        view.setCandidates("zz", candidates("一", "二", "这".repeat(690)))
        assertEquals(2, view.pageCount)
    }
}
