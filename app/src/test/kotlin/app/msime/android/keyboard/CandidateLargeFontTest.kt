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

    private fun strip110(size: Int): List<Drawn> = strip(size, 110)

    private fun strip(size: Int, height: Int = 137): List<Drawn> {
        val view = CandidateView(context)
        view.style = CandidateStyle(fontSizeSp = size)
        view.numberByPage = true
        view.setCandidates("nihao", candidates())
        return draw(view, height)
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
    fun aCandidateThatFitsItsOwnCellIsNeverShortened() {
        val long = listOf("测试一下", "测试记一下", "测试集一下", "测试", "侧室", "策", "测", "测试一下子就好了")
        for (size in listOf(18, 20, 22, 24)) {
            val view = CandidateView(context)
            view.style = CandidateStyle(fontSizeSp = size)
            view.setCandidates("ce", long.mapIndexed { index, text -> MsimeEngine.Candidate(text, "", "test", index) })
            val shown = draw(view, 137).map { it.text }
            assertTrue("$size $shown", shown.isNotEmpty() && shown.none { it.startsWith("…") })
        }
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
        assertEquals("", everySetting(110, listOf(words.first(), "1", "nihao"), ::strip110).joinToString("\n"))

    @Test
    fun nothingInTheExpandedGridTouchesAtAnyFontSize() =
        assertEquals("", everySetting(693, listOf(words.first(), "nihao"), ::grid).joinToString("\n"))

    private class Shown(val text: String, val size: Float, val left: Float, val right: Float, val baseline: Float)

    private val sentence = "今天天气很好我们一起去公园散步然后再去吃一顿火锅庆祝一下吧"

    private fun listed(vararg texts: String) =
        texts.mapIndexed { index, text -> MsimeEngine.Candidate(text, "", "test", index) }

    private fun View.shownText(height: Int): List<Shown> {
        measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, measuredWidth, measuredHeight)
        val drawn = ArrayList<Shown>()
        draw(object : Canvas(Bitmap.createBitmap(1080, height, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                val width = paint.measureText(text)
                val left = if (paint.textAlign == Paint.Align.CENTER) x - width / 2 else x
                drawn.add(Shown(text, paint.textSize, left, left + width, y))
            }
        })
        return drawn
    }

    private fun strip(vararg texts: String) = CandidateView(context).also { it.setCandidates("zz", listed(*texts)) }

    @Test
    fun theSizeDoesNotDependOnHowLongTheCandidateIs() {
        val drawn = listOf("你", "你好啊朋友们", sentence).map { word -> strip(word).shownText(137).single().size }
        assertEquals(1, drawn.distinct().size)
    }

    @Test
    fun aSentenceTooWideForTheStripShowsItsEndAfterAnEllipsis() {
        val long = sentence + sentence
        val shown = strip(long).shownText(137).single()
        assertTrue(shown.text, shown.text.startsWith("…") && long.endsWith(shown.text.drop(1)))
        assertTrue(shown.left >= 0f && shown.right <= 1080f)
    }

    @Test
    fun aShortCandidateTakesLessOfTheStripThanALongOne() {
        val (short, long) = strip("你", "你好朋友们").shownText(137).map { (it.left + it.right) / 2 }
        assertTrue("$short $long", long - short * 2 > short)
    }

    @Test
    fun candidatesCarryNoNumbersUntilAHardwareKeyboardTypes() {
        val view = strip("你", "呢", "泥")
        assertEquals(listOf("你", "呢", "泥"), view.shownText(137).map { it.text })
        view.numberByPage = true
        assertEquals(listOf("1", "你", "2", "呢", "3", "泥"), view.shownText(137).map { it.text })
    }

    @Test
    fun theExpandedGridShowsAWholeSentenceOverSeveralLinesAtTheSameSize() {
        val view = ExpandedCandidateView(context)
        view.setColumns(4)
        val long = sentence + sentence
        view.setCandidates(listed("你", long, "好"))
        val drawn = view.shownText(693).filterNot { it.text.contains('/') }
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
        view.setCandidates(listed(long, long, long, "好"))
        view.shownText(693)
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
        val short = chip.shownText(63).single().size
        chip.setText(long)
        val shown = chip.shownText(63).single()
        assertEquals(short, shown.size, 0f)
        assertTrue(shown.text, shown.text.startsWith("…") && long.endsWith(shown.text.drop(1)))
        assertTrue(shown.right <= 1080f)
    }
}
