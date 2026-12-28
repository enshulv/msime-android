/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.JapaneseForm
import app.msime.android.engine.PagingGroup
import app.msime.android.keyboard.CandidateView
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import java.time.Duration
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val SPRING_FRAMES = 60

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class PagingInvariantTest {
    private companion object {
        const val SCHEME_QUANPIN = 0
        const val SCHEME_SHUANGPIN = 1
        const val SCHEME_ZHUYIN = 4
    }

    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }

    private class Screen(private val view: CandidateView, private val scheme: Int) : HardwareTarget {
        var generation = 0
        var texts = listOf<String>()
        var selected: Int? = null
        private val zhuyin = scheme == SCHEME_ZHUYIN

        override fun screen() = HardwareScreen(
            shuangpinCodes = scheme == SCHEME_SHUANGPIN,
            fullPinyin = scheme == SCHEME_QUANPIN,
            zhuyin = zhuyin,
            composing = true,
            raw = "raw$generation",
            candidates = texts,
            pageSize = view.pageLength,
            page = view.page,
            split = view.pages
        )

        override fun show(highlight: Int) = view.highlight(highlight)

        override fun select(index: Int) {
            selected = index
        }

        override fun space() {
            selected = 0
        }

        override fun schemeKey(stroke: Stroke, highlight: Int, listOpen: Boolean): HardwareAction = if (!zhuyin) {
            HardwareAction.PassThrough
        } else {
            when (stroke.keyCode) {
                KeyEvent.KEYCODE_SPACE ->
                    if (listOpen) HardwareAction.SelectListed(highlight) else HardwareAction.OpenList

                KeyEvent.KEYCODE_PAGE_DOWN -> HardwareAction.Page(1, PagingGroup.PAGE)

                KeyEvent.KEYCODE_PAGE_UP -> HardwareAction.Page(-1, PagingGroup.PAGE)

                KeyEvent.KEYCODE_DPAD_DOWN -> HardwareAction.MoveHighlight(1)

                KeyEvent.KEYCODE_DPAD_UP -> HardwareAction.MoveHighlight(-1)

                else -> stroke.char?.let { HardwareAction.SelectNumbered(it - '0') } ?: HardwareAction.PassThrough
            }
        }

        override fun feed(char: Char) = false
        override fun keyedLiteral(char: Char) = Unit
        override fun finish(highlight: Int) = Unit
        override fun punctuate(char: Char, literal: Boolean, highlight: Int) = Unit
        override fun kana(char: Char) = Unit
        override fun feedPaged(char: Char, group: PagingGroup) = false
        override fun enter() = false
        override fun selectEdge(index: Int, last: Boolean) = Unit
        override fun commitQuanpin() = false
        override fun commitJapanese(form: JapaneseForm) = Unit
        override fun backspace() = Unit
        override fun deleteForward() = Unit
        override fun moveCaret(delta: Int) = Unit
        override fun cancel() = Unit
        override fun closePanel() = Unit
        override fun switchToEnglish() = Unit
        override fun toggle(shortcut: Shortcut) = false
        override fun punctuationLocked() = Unit
    }

    private fun CandidateView.sized(width: Int) {
        measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(137, View.MeasureSpec.EXACTLY)
        )
        layout(0, 0, measuredWidth, measuredHeight)
        draw(Canvas(Bitmap.createBitmap(measuredWidth, measuredHeight, Bitmap.Config.ARGB_8888)))
    }

    private fun run(scheme: Int, seed: Int) {
        val random = Random(seed)
        val view = CandidateView(context)
        view.numberByPage = true
        view.sized(1080)
        val target = Screen(view, scheme)
        val controller = HardwareController(target) { HardwareBindings.read(SettingsStore(FakeContext())) }
        val zhuyin = scheme == SCHEME_ZHUYIN
        fun press(keyCode: Int, char: Char? = null) {
            controller.onKeyDown(Stroke(keyCode, char), 0)
            controller.onKeyUp(keyCode, 0)
        }
        repeat(8) { round ->
            target.generation++
            target.texts = List(random.nextInt(2, 40)) {
                if (random.nextInt(4) == 0) "长".repeat(random.nextInt(100, 500)) + it else "字$it"
            }
            view.setCandidates("", target.texts.mapIndexed { i, t -> MsimeEngine.Candidate(t, "", "", i) }, zhuyin)
            if (zhuyin) press(KeyEvent.KEYCODE_SPACE, ' ')
            val moves = mutableListOf<Int>()
            repeat(random.nextInt(0, 12)) {
                val move = random.nextInt(7)
                moves.add(move)
                when (move) {
                    0 -> press(KeyEvent.KEYCODE_PAGE_DOWN)
                    1 -> press(KeyEvent.KEYCODE_PAGE_UP)
                    2 -> press(KeyEvent.KEYCODE_DPAD_DOWN)
                    3 -> press(KeyEvent.KEYCODE_DPAD_UP)
                    4 -> view.nextPage()
                    5 -> view.prevPage()
                    else -> view.sized(if (random.nextBoolean()) 840 else 1080)
                }
            }
            val pages = view.pages
            val onPage = pages.startOf(view.page) until pages.end(view.page)
            target.selected = null
            val labelled = onPage.filter { view.label(it - onPage.first) != null }
            val where = "scheme $scheme seed $seed round $round moves $moves page $onPage"
            if (labelled.isNotEmpty() && random.nextBoolean()) {
                val index = labelled.random(random)
                val digit = view.label(index - onPage.first)!!.single()
                press(KeyEvent.KEYCODE_1 + (digit - '1'), digit)
                assertEquals("digit $digit, $where", index, target.selected)
            } else {
                val expected = view.highlighted.takeIf { it in onPage } ?: pages.firstNumbered(view.page)
                press(KeyEvent.KEYCODE_SPACE, ' ')
                if (expected in
                    onPage
                ) {
                    assertEquals(
                        "space, $where expected $expected highlighted ${view.highlighted}",
                        expected,
                        target.selected
                    )
                }
            }
        }
    }

    @Test
    fun theDigitOnScreenAndSpaceTakeWhatTheStripShows() {
        for (scheme in listOf(SCHEME_QUANPIN, SCHEME_SHUANGPIN, SCHEME_ZHUYIN)) {
            for (seed in 0 until 60) run(scheme, seed)
        }
    }

    private class Painted(bitmap: Bitmap) : Canvas(bitmap) {
        val words = mutableListOf<String>()
        val backgrounds = mutableListOf<RectF>()

        override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
            words.add(text)
        }

        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            backgrounds.add(RectF(rect))
        }
    }

    private fun CandidateView.paint(): Painted =
        Painted(Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)).also { draw(it) }

    private fun CandidateView.swipe(from: Float, to: Float) {
        for ((action, x) in listOf(MotionEvent.ACTION_DOWN to from, MotionEvent.ACTION_UP to to)) {
            val event = MotionEvent.obtain(0, 0, action, x, 70f, 0)
            dispatchTouchEvent(event)
            event.recycle()
        }
        repeat(SPRING_FRAMES) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
            computeScroll()
        }
    }

    private fun CandidateView.assertOneAnswer(target: Screen, where: String) {
        val painted = paint()
        val chosen = pages.selected(highlighted)
        assertEquals(where, target.texts.isEmpty(), chosen == null)
        assertEquals(where, target.texts.isEmpty(), pages.count == 0)
        if (target.texts.isEmpty()) {
            assertEquals(where, 0, page)
            assertEquals(where, null, label(0))
            assertTrue(where, painted.backgrounds.isEmpty())
            return
        }
        val onPage = pages.startOf(page) until pages.end(page)
        val shown = painted.words.filter { it.startsWith("字") || it.startsWith("长") }
        assertEquals(where, onPage.count(), shown.size)
        assertEquals(where, if (highlighted >= 0 && highlighted in onPage) 1 else 0, painted.backgrounds.size)
        for (index in onPage) {
            val number = label(index - onPage.first) ?: continue
            assertEquals(where, number.toInt() - 1, index - pages.firstNumbered(page))
        }
    }

    @Test
    fun everyCandidateCountSurvivesEveryKeyAndSwipe() {
        val keys = listOf(
            KeyEvent.KEYCODE_BACK to null,
            KeyEvent.KEYCODE_VOLUME_UP to null,
            KeyEvent.KEYCODE_A to 'a',
            KeyEvent.KEYCODE_PAGE_DOWN to null,
            KeyEvent.KEYCODE_PAGE_UP to null,
            KeyEvent.KEYCODE_DPAD_RIGHT to null,
            KeyEvent.KEYCODE_SPACE to ' ',
            KeyEvent.KEYCODE_1 to '1'
        )
        val probe = CandidateView(context).also { it.sized(1080) }
        val full = probe.pageLength
        val lists = listOf(0, 1, full, full + 1).map { count -> List(count) { "字$it" } } +
            listOf(listOf("长".repeat(400)))
        for (texts in lists) {
            val view = CandidateView(context)
            view.numberByPage = true
            view.sized(1080)
            val target = Screen(view, SCHEME_QUANPIN)
            val controller = HardwareController(target) { HardwareBindings.read(SettingsStore(FakeContext())) }
            fun set(shown: List<String>) {
                target.generation++
                target.texts = shown
                view.setCandidates("", shown.mapIndexed { i, t -> MsimeEngine.Candidate(t, "", "", i) })
            }
            fun check(step: String) = view.assertOneAnswer(target, "${target.texts.size} candidates, $step")
            for (start in listOf(texts, listOf())) {
                set(texts)
                check("shown")
                if (start.isEmpty()) set(start)
                for ((keyCode, char) in keys) {
                    target.selected = null
                    controller.onKeyDown(Stroke(keyCode, char), 0)
                    controller.onKeyUp(keyCode, 0)
                    check("key $keyCode")
                    val picked = target.selected ?: continue
                    assertTrue(
                        "key $keyCode picked $picked of ${target.texts.size}",
                        picked in 0 until maxOf(1, target.texts.size)
                    )
                }
                view.swipe(900f, 100f)
                check("swipe left")
                view.swipe(100f, 900f)
                check("swipe right")
                view.nextPage()
                check("next page")
                view.prevPage()
                check("previous page")
                set(listOf())
                check("emptied")
                view.nextPage()
                check("next page after emptied")
            }
        }
    }
}
