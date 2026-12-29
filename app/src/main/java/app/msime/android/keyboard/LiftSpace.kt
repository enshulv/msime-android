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
import kotlin.math.roundToInt

private const val TALLEST_NUMERATOR = 2
private const val TALLEST_DENOMINATOR = 3

class LiftSpace @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var liftDp = 0
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
        }

    init {
        isClickable = true
        isSoundEffectsEnabled = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wanted = (liftDp * resources.displayMetrics.density).roundToInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), wanted.coerceIn(0, maxOf(room(), Int.MAX_VALUE / 2)))
    }

    private fun room(): Int {
        val column = parent as? ViewGroup ?: return 0
        var taken = rootView.findViewById<View>(R.id.ime_root)?.paddingBottom ?: 0
        for (index in 0 until column.indexOfChild(this)) {
            val above = column.getChildAt(index)
            if (above.visibility != GONE) taken += above.measuredHeight
        }
        val tallest = resources.displayMetrics.heightPixels * TALLEST_NUMERATOR / TALLEST_DENOMINATOR
        return maxOf(0, tallest - taken)
    }
}
