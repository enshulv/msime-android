/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import app.msime.android.R

private const val COLUMN_FRACTION = 0.15f

class ColumnFrame @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ViewGroup(context, attrs) {
    private val keyboard: KeyboardView
        get() = findViewById(R.id.keyboard_view)

    private val column: ReadingColumn
        get() = findViewById(R.id.reading_column)

    var showsColumn = false
        set(value) {
            if (field == value) return
            field = value
            keyboard.leadingFraction = if (value) COLUMN_FRACTION else 0f
            column.visibility = if (value) View.VISIBLE else View.GONE
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val keys = keyboard
        var height = 0
        if (keys.visibility != View.GONE) {
            keys.measure(widthMeasureSpec, getChildMeasureSpec(heightMeasureSpec, 0, keys.layoutParams.height))
            height = keys.measuredHeight
        }
        val room = keys.columnBounds(width, height)
        column.cornerRadiusPx = keys.columnCornerRadius
        column.measure(
            MeasureSpec.makeMeasureSpec(maxOf(0, room.width()), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(maxOf(0, room.height()), MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val height = bottom - top
        keyboard.layout(0, 0, right - left, height)
        val room = keyboard.columnBounds(right - left, height)
        column.layout(room.left, room.top, room.left + column.measuredWidth, room.top + column.measuredHeight)
    }
}
