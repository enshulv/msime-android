/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import kotlin.math.roundToInt

class KeyAreaFrame @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val editorLine = (EDITOR_LINE_DP * resources.displayMetrics.density).roundToInt()
        val room = maxOf(0, MeasureSpec.getSize(heightMeasureSpec) - editorLine)
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST))
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE || child.measuredHeight <= measuredHeight) continue
            child.measure(
                MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
            )
        }
    }

    private companion object {
        const val EDITOR_LINE_DP = 48f
    }
}
