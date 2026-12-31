/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import app.msime.android.R
import app.msime.android.theme.Ui

private fun primary(context: Context) = Ui.attrColor(context, com.google.android.material.R.attr.colorPrimary)

private fun empty(context: Context) =
    Ui.attrColor(context, com.google.android.material.R.attr.colorSurfaceContainerHighest)

@SuppressLint("ViewConstructor")
class HeatCalendarView(context: Context, private val cells: List<HeatCell>, private val onPick: (HeatCell) -> Unit) :
    View(context) {
    private val step = Ui.dp(context, 16f)
    private val gap = Ui.dp(context, 2f)
    private val leading = cells.firstOrNull()?.date?.dayOfWeek?.value?.minus(1) ?: 0
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var touched: HeatCell? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension((leading + cells.size + 6) / 7 * step - gap, 7 * step - gap)
    }

    override fun onDraw(canvas: Canvas) {
        cells.forEachIndexed { index, cell ->
            val slot = leading + index
            val left = (slot / 7 * step).toFloat()
            val top = (slot % 7 * step).toFloat()
            paint.color = if (cell.level == 0) empty(context) else primary(context)
            if (cell.level > 0) paint.alpha = 255 * cell.level / 4
            canvas.drawRect(left, top, left + step - gap, top + step - gap, paint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val slot = event.x.toInt() / step * 7 + event.y.toInt() / step
        touched = cells.getOrNull(slot - leading)
        if (event.action == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean {
        touched?.let(onPick)
        return super.performClick()
    }
}

@SuppressLint("ViewConstructor")
class HourBarsView(context: Context, private val chars: List<Long>) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelGap = Ui.dp(context, 6f).toFloat()
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Ui.attrColor(context, com.google.android.material.R.attr.colorOnSurfaceVariant)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, context.resources.displayMetrics)
        textAlign = Paint.Align.CENTER
    }

    init {
        contentDescription = chars.withIndex()
            .filter { it.value > 0 }
            .joinToString(context.getString(R.string.statistics_hour_separator)) {
                context.getString(R.string.statistics_hour_chars, it.index, it.value)
            }
    }

    override fun onDraw(canvas: Canvas) {
        val slot = width.toFloat() / chars.size
        val baseline = height - ink.fontMetrics.descent
        val floor = baseline + ink.fontMetrics.ascent - labelGap
        val max = chars.maxOrNull()?.takeIf { it > 0 } ?: 1
        chars.forEachIndexed { hour, value ->
            paint.color = if (value == 0L) empty(context) else primary(context)
            val top = floor - maxOf(Ui.dp(context, 2f).toFloat(), floor * value / max)
            canvas.drawRect(hour * slot + slot * 0.15f, top, (hour + 1) * slot - slot * 0.15f, floor, paint)
        }
        for (hour in listOf(0, 6, 12, 18)) canvas.drawText("$hour", (hour + 0.5f) * slot, baseline, ink)
    }
}
