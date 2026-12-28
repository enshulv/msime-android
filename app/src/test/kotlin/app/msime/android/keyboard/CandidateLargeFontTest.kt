/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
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
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-420dpi")
class CandidateLargeFontTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Drawn(val text: String, val size: Float, val ink: RectF)

    private val words = listOf("你好", "你号", "拟好", "泥蒿", "你哈哦", "你", "逆号", "尼豪")

    private fun candidates() = words.mapIndexed { index, text -> MsimeEngine.Candidate(text, "nihao", "test", index) }

    private fun draw(view: View, height: Int): List<Drawn> {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val drawn = ArrayList<Drawn>()
        view.draw(object : Canvas(Bitmap.createBitmap(1080, height, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                val bounds = Rect().also { paint.getTextBounds(text, 0, text.length, it) }
                val start = if (paint.textAlign == Paint.Align.CENTER) x - paint.measureText(text) / 2 else x
                drawn.add(Drawn(text, paint.textSize, RectF(bounds).apply { offset(start, y) }))
            }
        })
        return drawn
    }

    private fun strip(size: Int): List<Drawn> {
        val view = CandidateView(context)
        view.style = CandidateStyle(fontSizeSp = size)
        view.numberByPage = true
        view.setCandidates("nihao", candidates())
        return draw(view, 137)
    }

    private fun grid(size: Int): List<Drawn> {
        val view = ExpandedCandidateView(context)
        view.style = CandidateStyle(fontSizeSp = size)
        view.setColumns(4)
        view.setCandidates(candidates())
        return draw(view, 693).filter { it.text in words || it.text == "nihao" }
    }

    private fun numberByCandidate(a: Drawn, b: Drawn) = listOf(a, b).any { it.text.all(Char::isDigit) }

    private fun clashes(drawn: List<Drawn>, height: Int, asAlways: Boolean): List<String> = drawn.indices.flatMap { i ->
        val a = drawn[i]
        val cut = a.ink.left < 0 || a.ink.top < 0 || a.ink.right > 1080 || a.ink.bottom > height
        val outside = if (cut) listOf("${a.text} cut ${a.ink}") else emptyList()
        outside + drawn.drop(i + 1)
            .filter { RectF.intersects(a.ink, it.ink) && !(asAlways && numberByCandidate(a, it)) }
            .map { "${a.text} ${a.ink} meets ${it.text} ${it.ink}" }
    }

    private fun everySetting(height: Int, parts: List<String>, render: (Int) -> List<Drawn>): List<String> =
        listOf(1.0f, 1.3f, 2.0f).flatMap { scale ->
            RuntimeEnvironment.setFontScale(scale)
            listOf(14, 20, 28).flatMap { size ->
                val drawn = render(size)
                val texts = drawn.map { it.text }
                assertEquals(emptyList<String>(), parts.filterNot { it in texts })
                clashes(drawn, height, scale == 1.0f && size == 20).map { "scale $scale size $size: $it" }
            }
        }

    @Test
    fun candidatesShareOneSizeAndKeepItWhenReadingsArrive() {
        RuntimeEnvironment.setFontScale(2.0f)
        val view = CandidateView(context)
        view.style = CandidateStyle(fontSizeSp = 28)
        var arrived = false
        val notes = mapOf("一" to "yi", "以" to "yi", "平" to "ping")
        view.comment = { if (arrived) notes.getValue(it.text) else "" }
        view.setCandidates(
            "yi",
            notes.keys.mapIndexed { index, text ->
                MsimeEngine.Candidate(text, "", "test", index)
            }
        )
        fun sizes() = draw(view, 137).filter { it.text in notes }.map { it.size }

        val before = sizes()
        arrived = true
        val after = sizes()

        assertEquals(3, before.size)
        assertEquals(1, before.distinct().size)
        assertEquals(before, after)
    }

    @Test
    fun theCandidateSizeSettingStillEnlargesHanCandidatesUnderReadings() {
        val density = context.resources.displayMetrics.density

        val size = strip(28).first { it.text == words.first() }.size

        assertTrue("${size / density}dp", size >= 25f * density)
    }

    @Test
    fun eachStepOfTheCandidateSizeSettingDrawsHanCandidatesLarger() {
        val sizes = listOf(20, 24, 28).map { setting -> strip(setting).first { it.text == words.first() }.size }

        assertTrue("$sizes", sizes[0] < sizes[1] && sizes[1] < sizes[2])
    }

    @Test
    fun anEnglishCandidateLeavesTheHanSizesAlone() {
        val view = CandidateView(context)
        view.style = CandidateStyle(fontSizeSp = 28)
        val han = listOf("一", "平")
        fun show(texts: List<String>): List<Drawn> {
            view.setCandidates(
                "yi",
                texts.mapIndexed { index, text ->
                    MsimeEngine.Candidate(text, "yi", "test", index)
                }
            )
            return draw(view, 137)
        }
        fun hanSizes(drawn: List<Drawn>) = drawn.filter { it.text in han }.map { it.size }

        val without = hanSizes(show(han))
        val withEnglish = show(han + "go")

        assertEquals(2, without.size)
        assertEquals(without, hanSizes(withEnglish))
        assertEquals(emptyList<String>(), clashes(withEnglish, 137, false))
    }

    @Test
    fun nothingInTheStripTouchesAtAnyFontSize() =
        assertEquals("", everySetting(137, listOf(words.first(), "1", "nihao"), ::strip).joinToString("\n"))

    @Test
    fun nothingInTheExpandedGridTouchesAtAnyFontSize() =
        assertEquals("", everySetting(693, listOf(words.first(), "nihao"), ::grid).joinToString("\n"))
}
