/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.graphics.PorterDuff
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui

private const val BUTTON_DP = 48f

class OneHandedFrame @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    FrameLayout(context, attrs) {

    var onChange: (OneHanded) -> Unit = {}

    var mode = OneHanded.OFF
        set(value) {
            field = value
            showSideBar()
        }

    private val switchSide = button(R.string.one_handed_switch_side) { onChange(mode.otherSide()) }
    private val exit = button(R.string.one_handed_exit) { onChange(OneHanded.OFF) }
    private val sideBar = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        isClickable = true
        visibility = View.GONE
        addView(switchSide)
        addView(exit)
    }

    init {
        exit.setImageResource(R.drawable.ic_tool_one_handed_exit)
        addView(sideBar, LayoutParams(0, 0))
    }

    fun refreshColors() = showSideBar()

    private fun button(description: Int, onClick: () -> Unit): ImageButton {
        val size = Ui.dp(context, BUTTON_DP)
        return ImageButton(context).apply {
            contentDescription = context.getString(description)
            setBackgroundResource(android.R.drawable.list_selector_background)
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(size, size)
        }
    }

    private fun showSideBar() {
        sideBar.visibility = if (mode == OneHanded.OFF) View.GONE else View.VISIBLE
        val tint = ThemeManager.keyboardPalette(context).hint
        switchSide.setImageResource(
            if (mode == OneHanded.RIGHT) R.drawable.ic_material_chevron_left else R.drawable.ic_material_chevron_right
        )
        switchSide.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        exit.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        requestLayout()
    }

    private fun contents(): List<View> = (0 until childCount).map(::getChildAt).filter { it !== sideBar }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val window = MeasureSpec.getSize(widthMeasureSpec)
        val column = mode.keyColumn(window, resources.displayMetrics.density)
        val columnSpec = MeasureSpec.makeMeasureSpec(column.width, MeasureSpec.EXACTLY)
        val (filling, sized) = contents().partition { it.layoutParams.height == LayoutParams.MATCH_PARENT }
        var height = 0
        sized.forEach { child ->
            child.measure(columnSpec, getChildMeasureSpec(heightMeasureSpec, 0, child.layoutParams.height))
            if (child.visibility != View.GONE) height = maxOf(height, child.measuredHeight)
        }
        val exactHeight = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        filling.forEach { it.measure(columnSpec, exactHeight) }
        sideBar.measure(
            MeasureSpec.makeMeasureSpec(window - column.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
        setMeasuredDimension(window, height)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        val window = right - left
        val column = mode.keyColumn(window, resources.displayMetrics.density)
        contents().forEach { it.layout(column.left, 0, column.left + column.width, it.measuredHeight) }
        val sideLeft = if (column.left == 0) column.width else 0
        sideBar.layout(sideLeft, 0, sideLeft + window - column.width, bottom - top)
    }
}
