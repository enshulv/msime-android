/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import app.msime.android.R

class KeyAreaFrame @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {

    var windowWidth = 0

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val keys = findViewById<KeyboardView>(R.id.keyboard_view)
        keys.windowWidth = windowWidth
        if (!ShownScreen.of(resources, windowWidth).turnedSinceResources) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            return
        }
        val tallest = keys.heightFor(MeasureSpec.getSize(widthMeasureSpec))
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(tallest, MeasureSpec.AT_MOST))
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility == GONE || child.measuredHeight <= measuredHeight) continue
            child.measure(
                MeasureSpec.makeMeasureSpec(child.measuredWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
            )
        }
    }
}
