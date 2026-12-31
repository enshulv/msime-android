/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.os.Looper
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import app.msime.android.R
import app.msime.android.panels.PopupLayer
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-420dpi")
class LongPressAlternatesTest {
    private val context = RuntimeEnvironment.getApplication().also { it.setTheme(R.style.Theme_Msime) }
    private val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null) as FrameLayout
    private val overlay = root.findViewById<PopupLayer>(R.id.popup_overlay)
    private val keyboard = root.findViewById<KeyboardView>(R.id.keyboard_view)

    private fun touch(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        keyboard.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun fullStopPosition(pressed: MutableList<KeyAction>): Pair<Float, Float> {
        for (y in keyboard.height - 1 downTo 0 step 20) {
            for (x in 0 until keyboard.width step 20) {
                pressed.clear()
                touch(MotionEvent.ACTION_DOWN, x.toFloat(), y.toFloat())
                touch(MotionEvent.ACTION_UP, x.toFloat(), y.toFloat())
                if (pressed == listOf<KeyAction>(KeyAction.Punctuation('.'))) return x.toFloat() to y.toFloat()
            }
        }
        throw AssertionError("no full stop key")
    }

    @Test
    fun holdingTheZhuyinFullStopOffersItsOtherMarks() {
        keyboard.setLayout(KeyboardLayout.ZHUYIN)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2200, View.MeasureSpec.AT_MOST)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val pressed = mutableListOf<KeyAction>()
        val popup = KeyPopup(overlay)
        keyboard.setKeyPopup(popup)
        keyboard.setListener(object : KeyboardView.Listener {
            override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                pressed.add(key.action)
            }

            override fun onHeightChanged() = Unit
        })
        val (x, y) = fullStopPosition(pressed)
        touch(MotionEvent.ACTION_DOWN, x, y)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600))
        assertTrue(popup.isAltShowing)
        pressed.clear()
        touch(MotionEvent.ACTION_UP, x, y)
        assertEquals(listOf<KeyAction>(KeyAction.Literal("？")), pressed)
    }
}
