/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import kotlin.math.roundToInt

private const val WIDEST_SHARE = 0.92f

class SpellingRow @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ViewGroup(context, attrs) {
    private val density = resources.displayMetrics.density

    var mode = OneHanded.OFF
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val window = MeasureSpec.getSize(widthMeasureSpec)
        val height = (PreeditChip.HEIGHT_DP * density).roundToInt()
        val widest = (mode.keyColumn(window, density).width * WIDEST_SHARE).toInt()
        labels().forEach {
            it.measure(
                MeasureSpec.makeMeasureSpec(widest, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(window, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val start = mode.keyColumn(right - left, density).left
        labels().forEach { it.layout(start, 0, start + it.measuredWidth, it.measuredHeight) }
    }

    private fun labels(): List<View> = (0 until childCount).map(::getChildAt).filter { it.visibility != GONE }
}
