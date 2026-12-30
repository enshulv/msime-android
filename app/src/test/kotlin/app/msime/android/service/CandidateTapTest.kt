/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.app.Activity
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import app.msime.android.editor.Editors
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PAUSE_MS = 1000L
private const val GLANCE_MS = 300L

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h914dp-420dpi")
class CandidateTapTest {
    private val field = Editors.direct("")
    private lateinit var harness: ServiceHarness

    private fun start() {
        harness = ServiceHarness(editor = field)
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(harness.rootView)
    }

    private fun layOut() {
        val root = harness.rootView
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        harness.candidateStrip.draw(Canvas())
    }

    private fun rest(millis: Long) = shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)

    private fun firstCell(): RectF {
        val slots = harness.candidateStrip.javaClass.getDeclaredField("slots")
            .also { it.isAccessible = true }
            .get(harness.candidateStrip) as List<*>
        return (slots.first() as Pair<*, *>).second as RectF
    }

    private fun tapAboveTheFootOfTheStrip(dp: Float) {
        layOut()
        var x = firstCell().centerX()
        var y = harness.candidateStrip.height - dp * harness.rootView.resources.displayMetrics.density
        var at: View = harness.candidateStrip
        while (at !== harness.rootView) {
            x += at.left
            y += at.top
            at = at.parent as View
        }
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, down, action, x, y, 0)
            harness.rootView.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    private fun assertTheFirstWordIsChosen(pause: Long, aboveTheFoot: Float) {
        layOut()
        val word = harness.candidateStrip.candidates.first().text
        rest(pause)

        tapAboveTheFootOfTheStrip(aboveTheFoot)

        assertEquals("", harness.engine.raw())
        assertEquals(word, harness.screen)
    }

    @Test
    fun theFootOfTheStripChoosesAfterAPause() {
        start()
        harness.type("ni")

        assertTheFirstWordIsChosen(PAUSE_MS, 1f)
    }

    @Test
    fun aLowTapSoonAfterTheLastTouchedLetterChooses() {
        start()
        layOut()
        harness.type("n")
        touchTheLetter('i')

        assertTheFirstWordIsChosen(GLANCE_MS, 10f)
    }

    private fun touchTheLetter(letter: Char) {
        layOut()
        val view = harness.keyboardView
        fun hidden(name: String) = view.javaClass.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(view) as List<*>
        val rows = hidden("rows").map { row -> (row as List<*>).map { it as KeyboardLayouts.Key } }
        val wanted = KeyAction.Letter(letter)
        val row = rows.indexOfFirst { line -> line.any { it.action == wanted } }
        val column = rows[row].indexOfFirst { it.action == wanted }
        val face = (hidden("keyRects")[row] as List<*>)[column] as RectF
        var x = face.centerX()
        var y = face.centerY()
        var at: View = view
        while (at !== harness.rootView) {
            x += at.left
            y += at.top
            at = at.parent as View
        }
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, down, action, x, y, 0)
            harness.rootView.dispatchTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun theFootOfTheStripChoosesInShuangpin() {
        settingsPreferences().edit().putInt("chinese_scheme", 1).putInt("shuangpin_scheme", 0).commit()
        start()
        harness.type("ni")

        assertTheFirstWordIsChosen(PAUSE_MS, 1f)
    }

    @Test
    fun theFootOfTheStripChoosesOnNineKeys() {
        settingsPreferences().edit()
            .putInt(SettingKeys.AndroidKeyboardType.STORAGE, SettingsStore.KEYBOARD_9)
            .commit()
        start()
        "64".forEach { harness.press(KeyAction.Digit(it)) }

        assertTheFirstWordIsChosen(PAUSE_MS, 1f)
    }
}
