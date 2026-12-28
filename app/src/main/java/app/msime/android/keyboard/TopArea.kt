/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import app.msime.android.R
import kotlin.math.roundToInt

class TopArea @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val spellingHeight = (PreeditChip.ROW_DP * resources.displayMetrics.density).roundToInt()

    var rowHeight = (TopRowHeight.BASE_DP * resources.displayMetrics.density).roundToInt()
        set(value) {
            field = value
            requestLayout()
        }

    val fullHeight: Int
        get() = rowHeight + spellingHeight

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val spelling: View = findViewById(R.id.preedit_chip)
        val strip: View = findViewById(R.id.top_strip)
        strip.layoutParams.height = if (spelling.visibility == View.GONE) fullHeight else rowHeight
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
