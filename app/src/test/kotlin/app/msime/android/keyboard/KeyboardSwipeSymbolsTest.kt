/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h800dp-mdpi")
class KeyboardSwipeSymbolsTest {
    private val typed = mutableListOf<KeyAction>()
    private val keyboard = KeyboardView(RuntimeEnvironment.getApplication()).apply {
        setLayout(KeyboardLayout.QWERTY)
        setListener(object : KeyboardView.Listener {
            override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                typed.add(key.action)
            }

            override fun onHeightChanged() = Unit
        })
        measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun centre(letter: Char): RectF {
        fun field(name: String): Any? = KeyboardView::class.java.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(keyboard)
        val rows = field("rows") as List<*>
        val rects = field("keyRects") as List<*>
        rows.forEachIndexed { r, row ->
            (row as List<*>).forEachIndexed { c, key ->
                val action = (key as KeyboardLayouts.Key).action
                if (action == KeyAction.Letter(letter)) return (rects[r] as List<*>)[c] as RectF
            }
        }
        error("no key $letter")
    }

    private fun swipeDown(letter: Char) {
        val key = centre(letter)
        listOf(
            MotionEvent.ACTION_DOWN to key.centerY(),
            MotionEvent.ACTION_MOVE to key.centerY() + 40f,
            MotionEvent.ACTION_UP to key.centerY() + 40f
        ).forEach { (action, y) ->
            val event = MotionEvent.obtain(0, 0, action, key.centerX(), y, 0)
            keyboard.onTouchEvent(event)
            event.recycle()
        }
    }

    @Test
    fun aSwipeTypesTheCustomMarkTheCustomTextOrNothing() {
        keyboard.setSwipeSymbols(SwipeTable(mapOf("a" to ";", "d" to "{", "q" to "")), true, false)
        "asdq".forEach(::swipeDown)
        val expected = listOf(
            KeyAction.Punctuation(';'),
            KeyAction.Literal("#"),
            KeyAction.Literal("{")
        )
        assertEquals(expected, typed)
    }

    @Test
    fun aSwipeWhileComposingChineseOffersTheMarkToTheEngine() {
        keyboard.setSwipeSymbols(SwipeTable(mapOf("a" to ";")), true, false)
        keyboard.setSpelling(KeySpelling(composing = true, chinese = true))
        swipeDown('a')
        val swiped = typed.single() as KeyAction.Swiped
        assertEquals(";", swiped.symbol)
        assertEquals(KeyAction.Letter('a'), swiped.key.action)
    }
}
