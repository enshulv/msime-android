/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.persona

import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView

class Fingers(private val keyboard: () -> KeyboardView) {
    private class Point(val x: Float, val y: Float)

    fun down(key: String) = send(MotionEvent.ACTION_DOWN, listOf(0 to centre(key)))

    fun tap(key: String) {
        if (key in COLUMN_MARKS && find(key) == null) return tapColumn(COLUMN_MARKS.getValue(key))
        val at = centre(key)
        send(MotionEvent.ACTION_DOWN, listOf(0 to at))
        send(MotionEvent.ACTION_UP, listOf(0 to at))
    }

    fun overlap(first: String, second: String, between: () -> Unit) {
        val a = centre(first)
        send(MotionEvent.ACTION_DOWN, listOf(0 to a))
        between()
        val b = centre(second)
        val both = listOf(0 to a, 1 to b)
        send(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), both)
        send(MotionEvent.ACTION_POINTER_UP, both)
        send(MotionEvent.ACTION_UP, listOf(1 to b))
    }

    fun swipe(key: String, up: Boolean) {
        val at = centre(key)
        val end = Point(at.x, if (up) at.y - SWIPE_DISTANCE else at.y + SWIPE_DISTANCE)
        send(MotionEvent.ACTION_DOWN, listOf(0 to at))
        send(MotionEvent.ACTION_MOVE, listOf(0 to end))
        send(MotionEvent.ACTION_UP, listOf(0 to end))
    }

    private fun send(action: Int, pointers: List<Pair<Int, Point>>) {
        val properties = pointers.map { (id, _) -> MotionEvent.PointerProperties().also { it.id = id } }
        val coordinates = pointers.map { (_, at) ->
            MotionEvent.PointerCoords().also {
                it.x = at.x
                it.y = at.y
            }
        }
        val event = MotionEvent.obtain(
            0, 0, action, pointers.size, properties.toTypedArray(), coordinates.toTypedArray(),
            0, 0, 1f, 1f, 0, 0, 0, 0
        )
        keyboard().onTouchEvent(event)
        event.recycle()
    }

    private fun tapColumn(mark: String) {
        if (columnItem(mark) == null) tap("space")
        checkNotNull(columnItem(mark)) { "no $mark in the column" }.performClick()
    }

    private fun columnItem(mark: String): View? {
        val list = keyboard().rootView.findViewById<ViewGroup>(R.id.reading_column).getChildAt(0) as ViewGroup
        return (0 until list.childCount).map(list::getChildAt).firstOrNull { (it as TextView).text == mark }
    }

    private fun centre(name: String) = checkNotNull(find(name)) { "no key $name on the keyboard" }

    private fun find(name: String): Point? {
        val view = keyboard()
        layOut(view)
        val rows = field(view, "rows") as List<*>
        val rects = field(view, "keyRects") as List<*>
        rows.forEachIndexed { r, row ->
            (row as List<*>).forEachIndexed { c, key ->
                if (matches(key as KeyboardLayouts.Key, name)) {
                    val rect = (rects[r] as List<*>)[c] as RectF
                    return Point(rect.centerX(), rect.centerY())
                }
            }
        }
        return null
    }

    private fun matches(key: KeyboardLayouts.Key, name: String): Boolean {
        val action = key.action
        return when (name) {
            "space" -> action == KeyAction.Space

            "delete" -> action == KeyAction.Delete

            "enter" -> action == KeyAction.Enter

            "lang" -> action == KeyAction.Language

            ",", "." -> action is KeyAction.Punctuation && action.ascii == name.single()

            else -> when (action) {
                is KeyAction.Letter -> action.char.lowercaseChar() == name.single()
                is KeyAction.Group -> name.single() in action.letters
                is KeyAction.Digit -> action.digit == name.single()
                else -> key.label == name
            }
        }
    }

    private fun layOut(view: KeyboardView) {
        val root = view.rootView
        if (view.width > 0 && !root.isLayoutRequested && !view.isLayoutRequested) return
        root.measure(
            View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        check(view.width > 0 && view.height > 0) { "the keyboard has no size" }
    }

    private fun field(view: KeyboardView, name: String): Any? =
        KeyboardView::class.java.getDeclaredField(name).also { it.isAccessible = true }.get(view)

    private companion object {
        const val WIDTH = 411
        const val SWIPE_DISTANCE = 40f
        val COLUMN_MARKS = mapOf("," to "，", "." to "。")
    }
}
