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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class CandidateFixedSizeTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Drawn(val text: String, val size: Float, val left: Float, val right: Float, val baseline: Float)

    private val sentence = "今天天气很好我们一起去公园散步然后再去吃一顿火锅庆祝一下吧"

    private fun candidates(vararg texts: String) =
        texts.mapIndexed { index, text -> MsimeEngine.Candidate(text, "", "test", index) }

    private fun View.drawn(height: Int): List<Drawn> {
        measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, measuredWidth, measuredHeight)
        val drawn = ArrayList<Drawn>()
        draw(object : Canvas(Bitmap.createBitmap(1080, height, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                val width = paint.measureText(text)
                val left = if (paint.textAlign == Paint.Align.CENTER) x - width / 2 else x
                drawn.add(Drawn(text, paint.textSize, left, left + width, y))
            }
        })
        return drawn
    }

    private fun strip(vararg texts: String) = CandidateView(context).also { it.setCandidates("zz", candidates(*texts)) }

    @Test
    fun theSizeDoesNotDependOnHowLongTheCandidateIs() {
        val drawn = listOf("你", "你好啊朋友们", sentence).map { word -> strip(word).drawn(137).single().size }
        assertEquals(1, drawn.distinct().size)
    }

    @Test
    fun aSentenceTooWideForTheStripShowsItsEndAfterAnEllipsis() {
        val long = sentence + sentence
        val shown = strip(long).drawn(137).single()
        assertTrue(shown.text, shown.text.startsWith("…") && long.endsWith(shown.text.drop(1)))
        assertTrue(shown.left >= 0f && shown.right <= 1080f)
    }

    @Test
    fun aShortCandidateTakesLessOfTheStripThanALongOne() {
        val (short, long) = strip("你", "你好朋友们").drawn(137).map { (it.left + it.right) / 2 }
        assertTrue("$short $long", long - short * 2 > short)
    }

    @Test
    fun candidatesCarryNoNumbersUntilAHardwareKeyboardTypes() {
        val view = strip("你", "呢", "泥")
        assertEquals(listOf("你", "呢", "泥"), view.drawn(137).map { it.text })
        view.numberByPage = true
        assertEquals(listOf("1", "你", "2", "呢", "3", "泥"), view.drawn(137).map { it.text })
    }

    @Test
    fun theExpandedGridShowsAWholeSentenceOverSeveralLinesAtTheSameSize() {
        val view = ExpandedCandidateView(context)
        view.setColumns(4)
        val long = sentence + sentence
        view.setCandidates(candidates("你", long, "好"))
        val drawn = view.drawn(693).filterNot { it.text.contains('/') }
        val lines = drawn.filter { it.text.length > 1 }
        assertEquals(long, lines.joinToString("") { it.text })
        assertTrue(lines.size > 1)
        assertEquals(1, drawn.map { it.size }.distinct().size)
        assertTrue(drawn.all { it.left >= 0f && it.right <= 1080f })
        assertEquals(3, view.visibleCandidates().size)
    }

    @Test
    fun theExpandedPagesFollowWhatFits() {
        val view = ExpandedCandidateView(context)
        view.setColumns(4)
        val long = sentence.repeat(3)
        view.setCandidates(candidates(long, long, long, "好"))
        view.drawn(693)
        assertTrue(view.pageCount > 1)
        val seen = (0 until view.pageCount).flatMap { page ->
            (view.pages.startOf(page) until view.pages.end(page)).toList()
        }
        assertEquals((0..3).toList(), seen)
    }

    @Test
    fun aLongSpellingKeepsItsSizeAndShowsItsEnd() {
        val chip = PreeditChip(context)
        val long = "jin tian tian qi hen hao wo men yi qi qu gong yuan san bu ran hou zai qu chi huo guo"
        chip.setText("ni")
        val short = chip.drawn(63).single().size
        chip.setText(long)
        val shown = chip.drawn(63).single()
        assertEquals(short, shown.size, 0f)
        assertTrue(shown.text, shown.text.startsWith("…") && long.endsWith(shown.text.drop(1)))
        assertTrue(shown.right <= 1080f)
    }
}
