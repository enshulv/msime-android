/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import kotlin.math.roundToInt

private const val ACTIVE_BLOCK_DP = 36f
private const val ACTIVE_RADIUS_DP = 10f

class ToolbarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ViewGroup(context, attrs) {

    interface Listener {
        fun onMenu()
        fun onTool(tool: ToolbarTool)
        fun onEdit()
    }

    var listener: Listener? = null
    private var pinned: ImageButton? = null
    private var flagged: ImageButton? = null
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var activeTint: Int? = null

    init {
        setWillNotDraw(false)
    }

    fun show(tools: List<ToolbarTool>, tint: Int, active: Set<ToolbarTool>) {
        removeAllViews()
        activePaint.color = ThemeManager.toolbarActiveColor(context)
        val design = ThemeManager.keyboardSkin(context)
        activeTint = design?.let { ThemeManager.keyboardPalette(context).activeBackground }
        addButton(R.drawable.ic_grid_4, R.string.tool_menu, tint) { listener?.onMenu() }
        tools.forEach { tool ->
            val button = addButton(tool.icon, tool.title, tint) { listener?.onTool(tool) }
            button.isSelected = tool in active
            if (button.isSelected) activeTint?.let(button::setColorFilter)
        }
        listOfNotNull(flagged, pinned).forEach {
            it.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
            addView(it)
        }
    }

    fun pin(button: ImageButton?) {
        if (button === pinned) return
        pinned?.let(::removeView)
        pinned = button
        if (button == null) return
        button.scaleType = ImageView.ScaleType.CENTER
        addView(button)
    }

    fun flag(button: ImageButton?) {
        if (button === flagged) return
        flagged?.let(::removeView)
        flagged = button
        if (button == null) return
        button.scaleType = ImageView.ScaleType.CENTER
        button.editsOnLongPress()
        addView(button, childCount - listOfNotNull(pinned).size)
    }

    private fun addButton(icon: Int, title: Int, tint: Int, onClick: () -> Unit): ImageButton {
        val button = ImageButton(context)
        button.setImageResource(icon)
        button.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        button.contentDescription = context.getString(title)
        button.scaleType = ImageView.ScaleType.CENTER
        button.setBackgroundResource(android.R.drawable.list_selector_background)
        button.setOnClickListener { onClick() }
        button.editsOnLongPress()
        addView(button)
        return button
    }

    private fun View.editsOnLongPress() {
        setOnLongClickListener {
            listener?.onEdit()
            true
        }
    }

    private fun geometry(width: Int) = ToolbarGeometry(
        width.toFloat(),
        childCount,
        resources.displayMetrics.density,
        trailing = listOfNotNull(flagged, pinned).size
    )

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val cells = geometry(width)
        for (slot in 0 until childCount) {
            val left = cells.left(slot).roundToInt()
            val cellWidth = cells.right(slot).roundToInt() - left
            val button = getChildAt(slot)
            val offCentre = (2 * (cells.center(slot) - left) - cellWidth).roundToInt()
            button.setPadding(maxOf(0, offCentre), 0, maxOf(0, -offCentre), 0)
            button.measure(
                MeasureSpec.makeMeasureSpec(cellWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val cells = geometry(r - l)
        for (slot in 0 until childCount) {
            val left = cells.left(slot).roundToInt()
            getChildAt(slot).layout(left, 0, cells.right(slot).roundToInt(), b - t)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val cells = geometry(width)
        val half = Ui.dp(context, ACTIVE_BLOCK_DP) / 2f
        val radius = Ui.dp(context, ACTIVE_RADIUS_DP).toFloat()
        for (slot in 0 until childCount) {
            if (!getChildAt(slot).isSelected) continue
            val x = cells.center(slot)
            val y = height / 2f
            canvas.drawRoundRect(x - half, y - half, x + half, y + half, radius, radius, activePaint)
        }
        super.dispatchDraw(canvas)
    }
}
