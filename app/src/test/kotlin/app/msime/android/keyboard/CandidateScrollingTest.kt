/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val WIDTH = 390
private const val HEIGHT = 42
private const val EDGE = WIDTH - 47

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w390dp-h848dp-mdpi")
class CandidateScrollingTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val picked = ArrayList<Int>()
    private var settles = 0

    private class Recording(bitmap: Bitmap) : Canvas(bitmap) {
        val lefts = LinkedHashMap<String, Float>()

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            val left = if (paint.textAlign == Paint.Align.CENTER) x - paint.measureText(text) / 2 else x
            lefts[text] = left
        }
    }

    private val words = (0 until 30).map { "词$it".padEnd(60, '长') }

    private fun candidates(texts: List<String> = words) =
        texts.mapIndexed { index, text -> MsimeEngine.Candidate(text, "", "test", index) }

    private val view = CandidateView(context).apply {
        onPageChanged = { settles++ }
        setListener(object : CandidateView.Listener {
            override fun onCandidateSelected(indexInAll: Int) {
                picked.add(indexInAll)
            }

            override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) = Unit

            override fun onExpand() = Unit
        })
        setCandidates("ci", candidates())
        measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, WIDTH, HEIGHT)
    }

    private fun drawn(): Recording =
        Recording(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)).also { view.draw(it) }

    private fun touch(vararg steps: Pair<Int, Float>) {
        steps.forEachIndexed { index, (action, x) ->
            val event = MotionEvent.obtain(0, index * 400L, action, x, 20f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun drag(from: Float, to: Float) = touch(
        MotionEvent.ACTION_DOWN to from,
        MotionEvent.ACTION_MOVE to to,
        MotionEvent.ACTION_MOVE to to,
        MotionEvent.ACTION_UP to to
    )

    private fun tap(x: Float) = touch(MotionEvent.ACTION_DOWN to x, MotionEvent.ACTION_UP to x)

    private fun settle() {
        repeat(100) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            view.computeScroll()
        }
    }

    @Test
    fun theWordThatDoesNotFitShowsItsBeginningAtTheEdge() {
        val lefts = drawn().lefts

        assertTrue("$lefts", lefts.values.any { it < EDGE } && lefts.size >= 3)
        assertTrue("$lefts", lefts.values.last() < EDGE)
    }

    @Test
    fun draggingMovesTheWordsByTheSameDistanceAndChoosesNothing() {
        val before = drawn().lefts.getValue(words[2])

        drag(300f, 220f)
        settle()

        assertEquals(before - 62f, drawn().lefts.getValue(words[2]), 1.5f)
        assertEquals(emptyList<Int>(), picked)
        assertTrue(view.browsing)
    }

    @Test
    fun aTapAfterADragChoosesWhatIsUnderTheFinger() {
        drag(300f, 100f)
        settle()
        val (word, left) = drawn().lefts.entries.first { it.value >= 0f }.toPair()

        tap(left + 4f)

        assertEquals(listOf(words.indexOf(word)), picked)
    }

    @Test
    fun draggingPastTheStartSpringsBack() {
        val start = drawn().lefts.getValue(words[0])

        drag(50f, 250f)
        settle()

        assertEquals(start, drawn().lefts.getValue(words[0]), 1f)
        assertFalse(view.browsing)
    }

    @Test
    fun otherWordsStartAtTheLeftAndTheSameWordsStayWhereTheyWere() {
        drag(300f, 100f)
        settle()
        val scrolled = drawn().lefts

        view.setCandidates("ci", candidates())
        assertEquals(scrolled, drawn().lefts)
        view.setCandidates("c", candidates(words.reversed()))

        assertFalse(view.browsing)
        assertEquals(0, view.page)
    }

    @Test
    fun highlightingAWordOutOfSightBringsItIn() {
        view.highlight(12)

        val left = drawn().lefts.getValue(words[12])

        assertTrue("$left", left >= 0f && left < EDGE)
        view.highlight(1)
        assertTrue(drawn().lefts.getValue(words[1]) >= 0f)
    }

    @Test
    fun theViewIsToldOnceTheStripComesToRestNotWhileTheFingerMovesIt() {
        touch(
            MotionEvent.ACTION_DOWN to 300f,
            MotionEvent.ACTION_MOVE to 200f,
            MotionEvent.ACTION_MOVE to 60f
        )
        assertEquals(0, settles)

        touch(MotionEvent.ACTION_UP to 60f)
        settle()

        assertEquals(1, settles)
    }

    private fun slide(from: Float, to: Float, millis: Long, restedFor: Long = 0) {
        listOf(
            Triple(MotionEvent.ACTION_DOWN, from, 0L),
            Triple(MotionEvent.ACTION_MOVE, to, millis),
            Triple(MotionEvent.ACTION_MOVE, to, millis + restedFor),
            Triple(MotionEvent.ACTION_UP, to, millis + restedFor)
        ).forEach { (action, x, at) ->
            val event = MotionEvent.obtain(0, at, action, x, 20f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun aSlowPressThatStaysWithinEighteenDpChooses() {
        drawn()

        slide(50f, 67f, 100, restedFor = 300)

        assertEquals(listOf(0), picked)
    }

    @Test
    fun aPressThatGoesPastEighteenDpScrollsFromThereAndChoosesNothing() {
        val before = drawn().lefts.getValue(words[2])

        slide(300f, 281f, 100, restedFor = 300)
        settle()

        assertEquals(before - 1f, drawn().lefts.getValue(words[2]), 0.5f)
        assertEquals(emptyList<Int>(), picked)
    }

    @Test
    fun aQuickSwipeScrollsAndChoosesNothing() {
        val before = drawn().lefts.getValue(words[2])

        slide(300f, 260f, 40)
        settle()

        assertEquals(before - 22f, drawn().lefts.getValue(words[2]), 1.5f)
        assertEquals(emptyList<Int>(), picked)
    }

    private fun pressThenReplace(next: List<String>) {
        view.setCandidates("ci", candidates(listOf("甲", "乙", "丙")))
        drawn()
        touch(MotionEvent.ACTION_DOWN to 20f)
        view.setCandidates("ci", candidates(next))
        drawn()
        touch(MotionEvent.ACTION_UP to 20f)
    }

    @Test
    fun aWordThatMovesWhileItIsHeldIsStillTheOneChosen() {
        pressThenReplace(listOf("丙", "乙", "甲"))

        assertEquals(listOf(2), picked)
    }

    @Test
    fun aWordThatLeavesWhileItIsHeldChoosesNothing() {
        pressThenReplace(listOf("丁", "戊", "己"))

        assertEquals(emptyList<Int>(), picked)
    }

    @Test
    fun aScreenReaderCanTurnToTheWordsFurtherOn() {
        val first = view.visibleCandidates().map { it.label }

        assertTrue(view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null))

        assertTrue(view.visibleCandidates().map { it.label }.none { it in first })
    }
}
