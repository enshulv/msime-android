/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.content.res.Configuration
import android.util.AttributeSet
import android.view.View
import android.widget.LinearLayout
import app.msime.android.R
import kotlin.math.roundToInt

private const val SIDEWAYS_BASE_DP = 44f
private const val SPELLING_WIDTH_SHARE = 0.4f

class TopArea @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val sidewaysExtra =
        (SIDEWAYS_BASE_DP * resources.displayMetrics.density).toInt() -
            (TopRowHeight.BASE_DP * resources.displayMetrics.density).roundToInt()
    private val spellingHeight = (PreeditChip.ROW_DP * resources.displayMetrics.density).roundToInt()

    var rowHeight = (TopRowHeight.BASE_DP * resources.displayMetrics.density).roundToInt()
        set(value) {
            field = value
            requestLayout()
        }

    private val sideways: Boolean
        get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    val fullHeight: Int
        get() = rowHeight + if (sideways) sidewaysExtra else spellingHeight

    val heightBesideSpelling: Int
        get() = fullHeight - if (findViewById<View>(R.id.preedit_chip).visibility == View.GONE) 0 else spellingHeight

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val spelling: View = findViewById(R.id.preedit_chip)
        val strip: View = findViewById(R.id.top_strip)
        if (sideways) {
            placeSideBySide(spelling, strip, MeasureSpec.getSize(widthMeasureSpec))
        } else {
            strip.layoutParams.height = if (spelling.visibility == View.GONE) fullHeight else rowHeight
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun placeSideBySide(spelling: View, strip: View, width: Int) {
        orientation = HORIZONTAL
        val besides = strip.layoutParams as LayoutParams
        besides.width = 0
        besides.weight = 1f
        besides.height = fullHeight
        if (spelling.visibility == View.GONE) return
        spelling.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val leading = spelling.layoutParams as LayoutParams
        leading.width = minOf(spelling.measuredWidth, (width * SPELLING_WIDTH_SHARE).roundToInt())
        leading.topMargin = if (strip.visibility == View.GONE) 0 else (fullHeight - spellingHeight) / 2
    }
}
