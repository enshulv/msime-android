/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PITCH_PER_CAP = 163f / 129f

private class Stroke(val key: Char, val dx: Float, val dy: Float, val hold: Long, val gap: Long)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-420dpi")
class FirstRowClaimTest {
    private val field = Editors.direct("")
    private val harness = ServiceHarness(editor = field)
    private val view: KeyboardView = harness.keyboardView
    private val root = harness.rootView

    init {
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(root)
    }

    private fun layOut() {
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        harness.candidateStrip.draw(Canvas())
    }

    private fun read(name: String) =
        KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view) as List<*>

    private fun letter(char: Char): RectF {
        val rows = read("rows").map { it as List<*> }
        val wanted = KeyAction.Letter(char)
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == wanted } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == wanted }
        return (read("keyRects")[row] as List<*>)[column] as RectF
    }

    private fun place(child: View): Pair<Float, Float> {
        var x = 0f
        var y = 0f
        var at: View = child
        while (at !== root) {
            x += at.left
            y += at.top
            at = at.parent as View
        }
        return x to y
    }

    private fun spot(stroke: Stroke): Pair<Float, Float> {
        val face = letter(stroke.key)
        val across = letter('w').centerX() - letter('q').centerX()
        val along = face.height() * PITCH_PER_CAP
        val (left, top) = place(view)
        return left + face.centerX() + stroke.dx * across to top + face.centerY() + stroke.dy * along
    }

    private fun send(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        root.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun rest(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private fun type(vararg strokes: Stroke) = strokes.forEach {
        layOut()
        val (x, y) = spot(it)
        send(MotionEvent.ACTION_DOWN, x, y)
        rest(it.hold)
        send(MotionEvent.ACTION_UP, x, y)
        rest(it.gap)
    }

    private val typed get() = harness.engine.raw()

    @Test
    fun aHurriedLetterJustAboveTheFirstRowIsNotAPickedCandidate() {
        type(
            Stroke('n', -0.216f, -0.07f, 68, 96),
            Stroke('i', -0.241f, 0.295f, 92, 17),
            Stroke('y', 0.281f, -0.009f, 80, 32),
            Stroke('o', -0.098f, -0.603f, 99, 25)
        )

        assertEquals("niyo", typed)
    }

    @Test
    fun theFirstLetterJustAboveTheFirstRowDoesNotOpenTheToolbar() {
        type(Stroke('w', -0.028f, -0.49f, 76, 73))

        assertEquals("w", typed)
    }

    @Test
    fun aFirstLetterPastTheEdgeOfItsKeyGoesToTheKeyItIsNearest() {
        type(Stroke('w', 0.501f, -0.425f, 92, 71))

        assertEquals("e", typed)
    }

    @Test
    fun theIdleToolbarStillTakesATapTwentyDpBelowItsMiddle() {
        layOut()
        val strip = harness.candidateStrip.parent as View
        val (x, _) = spot(Stroke('w', 0f, 0f, 0, 0))
        val y = place(strip).second + strip.height / 2f + 20f * strip.resources.displayMetrics.density

        send(MotionEvent.ACTION_DOWN, x, y)
        send(MotionEvent.ACTION_UP, x, y)

        assertEquals("", typed)
    }

    @Test
    fun twoFingersAcrossTheTopEdgeTypeBothInTheOrderTheyLanded() {
        type(Stroke('n', 0f, 0f, 60, 100))
        layOut()
        val (ix, iy) = spot(Stroke('i', 0f, 0f, 0, 0))
        val (ox, oy) = spot(Stroke('o', 0f, -0.55f, 0, 0))
        val properties = Array(2) { index -> MotionEvent.PointerProperties().also { it.id = index } }
        val places = arrayOf(ix to iy, ox to oy).map { (x, y) ->
            MotionEvent.PointerCoords().also {
                it.x = x
                it.y = y
            }
        }.toTypedArray()
        fun both(action: Int, count: Int, first: Int = 0) {
            val event = MotionEvent.obtain(
                0, 0, action, count,
                properties.copyOfRange(first, 2),
                places.copyOfRange(first, 2),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
            )
            root.dispatchTouchEvent(event)
            event.recycle()
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT

        both(MotionEvent.ACTION_DOWN, 1)
        rest(30)
        both(MotionEvent.ACTION_POINTER_DOWN or second, 2)
        rest(30)
        both(MotionEvent.ACTION_POINTER_UP, 2)
        both(MotionEvent.ACTION_UP, 1, first = 1)

        assertEquals("nio", typed)
    }
}
