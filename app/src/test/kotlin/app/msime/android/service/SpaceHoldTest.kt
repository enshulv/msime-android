/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import android.graphics.RectF
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class SpaceHoldTest {
    private fun ServiceHarness.holdSpace() {
        val keyboard = keyboardView
        keyboard.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        keyboard.layout(0, 0, keyboard.measuredWidth, keyboard.measuredHeight)
        fun field(name: String) =
            KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(keyboard) as List<*>
        val rows = field("rows").map { it as List<*> }
        val row = rows.indexOfFirst { line -> line.any { (it as KeyboardLayouts.Key).action == KeyAction.Space } }
        val column = rows[row].indexOfFirst { (it as KeyboardLayouts.Key).action == KeyAction.Space }
        val cell = (field("keyRects")[row] as List<*>)[column] as RectF
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(0, 0, action, cell.centerX(), cell.centerY(), 0)
            keyboard.onTouchEvent(event)
            event.recycle()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1000))
        }
    }

    @Test
    fun holdingSpaceWithoutVoiceTypesTheSpace() {
        val harness = ServiceHarness()
        harness.holdSpace()
        assertEquals(emptyList<String>(), harness.menu())
        assertEquals(listOf(" "), harness.committed)
    }

    @Test
    fun holdingSpaceWhileComposingPicksTheFirstWord() {
        val harness = ServiceHarness()
        harness.type("ni")
        val first = harness.engine.candidates().first().text
        harness.holdSpace()
        assertEquals(listOf(first), harness.committed)
    }

    @Test
    fun theFunctionMenuCanStillHideTheKeyboard() {
        val harness = ServiceHarness()
        harness.openMenuPanel()
        val texts = mutableListOf<String>()
        fun walk(view: View) {
            if (view is android.widget.TextView) texts.add(view.text.toString())
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) walk(view.getChildAt(i))
        }
        walk(harness.menuPanel)
        for (label in listOf(
            R.string.chrome_clipboard,
            R.string.chrome_emoji,
            R.string.chrome_symbols,
            R.string.chrome_settings,
            R.string.chrome_hide
        )) {
            val wanted = application.getString(label)
            assertEquals(wanted, true, wanted in texts)
        }
    }
}
