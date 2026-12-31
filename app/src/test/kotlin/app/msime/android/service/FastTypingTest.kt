/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val QUICKLY = 120L
private const val AFTER_A_PAUSE = 700L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class FastTypingTest {
    private val field = Editors.direct("")
    private val harness = ServiceHarness(editor = field)
    private val view: KeyboardView = harness.keyboardView
    private val strip: View

    init {
        Robolectric.buildActivity(Activity::class.java).setup().visible().get().setContentView(harness.rootView)
        layOut()
        strip = harness.candidateStrip.parent as View
    }

    private fun layOut() {
        val root = harness.rootView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    private fun read(name: String) =
        KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view) as List<*>

    private fun cell(action: KeyAction): RectF {
        val rows = read("rows").map { it as List<*> }
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == action } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == action }
        return (read("keyRects")[row] as List<*>)[column] as RectF
    }

    private fun letter(char: Char) = cell(KeyAction.Letter(char))

    private fun rest(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private fun send(target: View, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        target.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun tap(x: Float, y: Float, target: View = view) {
        send(target, MotionEvent.ACTION_DOWN, x, y)
        send(target, MotionEvent.ACTION_UP, x, y)
    }

    private fun aboveTheKeys(x: Float, by: Float) {
        layOut()
        harness.candidateStrip.draw(Canvas())
        tap(x, strip.height - by, strip)
    }

    private fun typeOne(char: Char, then: Long) {
        tap(letter(char).centerX(), letter(char).centerY())
        rest(then)
    }

    private val typed get() = harness.engine.raw()

    @Test
    fun whileTypingFastTheFirstRowReachesAQuarterOfAKeyUpOverTheCandidates() {
        typeOne('n', QUICKLY)

        aboveTheKeys(letter('o').centerX(), 11f)

        assertEquals("no", typed)
    }

    @Test
    fun whileTypingFastTheFirstRowReachesUpOverTheToolbarToo() {
        typeOne('n', 0)
        harness.press(KeyAction.Space)
        rest(QUICKLY)

        aboveTheKeys(letter('o').centerX(), 11f)

        assertEquals("o", typed)
    }

    @Test
    fun afterAPauseTheFootOfTheCandidatesIsAsNarrowAsBefore() {
        typeOne('n', AFTER_A_PAUSE)
        val first = harness.engine.candidates().first().text

        aboveTheKeys(20f, 11f)

        assertEquals(first, field.text)
    }

    @Test
    fun aFingerRestingOnTheCandidatesKeepsTheNarrowBoundaries() {
        typeOne('n', QUICKLY)
        layOut()
        harness.candidateStrip.draw(Canvas())
        send(strip, MotionEvent.ACTION_DOWN, 20f, 5f)
        val shift = cell(KeyAction.Shift)

        tap(shift.right - 6f, letter('z').centerY())

        assertEquals("n'", typed)
    }

    @Test
    fun whileTypingFastTheOuterLettersReachIntoTheKeysBesideThem() {
        typeOne('n', QUICKLY)
        tap(cell(KeyAction.Shift).right - 6f, letter('z').centerY())
        rest(QUICKLY)

        tap(cell(KeyAction.Delete).left + 6f, letter('m').centerY())

        assertEquals("nzm", typed)
    }

    @Test
    fun theCommaKeepsTheSameBoundaryHoweverFastTheTyping() {
        typeOne('n', QUICKLY)
        val first = harness.engine.candidates().first().text
        val comma = cell(KeyAction.Punctuation(','))

        tap(comma.centerX(), comma.top + comma.height() * 0.2f)

        assertTrue(field.text.toString().startsWith(first))
    }

    @Test
    fun theSpaceBarKeepsTheSameBoundaryHoweverFastTheTyping() {
        typeOne('n', QUICKLY)
        val first = harness.engine.candidates().first().text
        val space = cell(KeyAction.Space)

        tap(letter('b').centerX(), space.top + 10f)

        assertEquals(first, field.text)
    }
}
