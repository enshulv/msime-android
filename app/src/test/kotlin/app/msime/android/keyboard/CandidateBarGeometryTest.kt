/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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

private const val WIDTH = 390
private const val STRIP = 52
private const val SPELLING = 22

private val LONG = "测".repeat(60)
private val LONGER = "试".repeat(80)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w390dp-h848dp-mdpi")
class CandidateBarGeometryTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Text(val text: String, val left: Float, val width: Float, val size: Float, val baseline: Float)

    private class Recording(bitmap: Bitmap) : Canvas(bitmap) {
        val texts = ArrayList<Text>()
        val boxes = ArrayList<RectF>()

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            val width = paint.measureText(text)
            val left = if (paint.textAlign == Paint.Align.CENTER) x - width / 2 else x
            texts.add(Text(text, left, width, paint.textSize, y))
        }

        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            boxes.add(RectF(rect))
        }
    }

    private fun View.record(height: Int): Recording {
        measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, measuredWidth, measuredHeight)
        return Recording(Bitmap.createBitmap(WIDTH, measuredHeight, Bitmap.Config.ARGB_8888)).also { draw(it) }
    }

    private fun strip(vararg words: String, style: CandidateStyle = CandidateStyle()): CandidateView {
        val view = CandidateView(context)
        view.style = style
        view.setCandidates("ce", words.mapIndexed { index, word -> MsimeEngine.Candidate(word, "", "test", index) })
        return view
    }

    private fun spelling(): Text {
        val chip = PreeditChip(context)
        chip.setText("ce'shi")
        return chip.record(SPELLING).texts.single()
    }

    @Test
    fun theSpellingAndTheCandidatesTogetherTakeSeventyFourDp() {
        assertEquals(STRIP, TopRowHeight.pixels(100, 848, 1f))
        assertEquals(SPELLING, PreeditChip.ROW_DP.toInt())
    }

    @Test
    fun theSpellingIsFifteenAndItsDescendersStayInsideTheRow() {
        val drawn = spelling()

        assertEquals(15f, drawn.size, 0.1f)
        assertTrue("${drawn.baseline}", drawn.baseline in 16f..18f)
    }

    @Test
    fun theFirstCandidateStartsUnderTheSpelling() {
        val first = strip(LONG, "测试").record(STRIP).texts.first()

        assertEquals(spelling().left, first.left, 1f)
    }

    @Test
    fun theDefaultSizeDrawsCandidatesAtTwentyOne() {
        assertEquals(21f, strip("测试").record(STRIP).texts.single().size, 0.1f)
    }

    @Test
    fun candidatesArePackedFromTheStartWithAFixedSpacing() {
        val (first, second) = strip(LONG, LONGER).record(STRIP).texts

        assertEquals(first.left + first.width + 25f, second.left, 1f)
    }

    @Test
    fun theLastCandidateStillAnswersUpToTheExpandButton() {
        val view = strip("一", "二")
        val picked = ArrayList<Int>()
        view.setListener(object : CandidateView.Listener {
            override fun onCandidateSelected(indexInAll: Int) {
                picked.add(indexInAll)
            }

            override fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float) = Unit

            override fun onExpand() = Unit
        })
        view.record(STRIP)

        for (action in listOf(android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP)) {
            val event = android.view.MotionEvent.obtain(0, 0, action, WIDTH - 60f, 20f, 0)
            view.dispatchTouchEvent(event)
            event.recycle()
        }

        assertEquals(listOf(1), picked)
    }

    @Test
    fun theMarkedCandidateHasABoxThatHugsItAboveAGapToTheKeys() {
        val recording = strip(LONG, "测试", style = CandidateStyle(firstBackground = true)).record(STRIP)
        val box = recording.boxes.single()
        val word = recording.texts.first()

        assertEquals(word.left - 12.5f, box.left, 1f)
        assertEquals(word.left + word.width + 12.5f, box.right, 1f)
        assertEquals(33f, box.height(), 1f)
        assertTrue("$box", box.top >= 0f && STRIP - box.bottom in 13f..14f)
    }
}
