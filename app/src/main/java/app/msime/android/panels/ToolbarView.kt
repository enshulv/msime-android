/*
 * SPDX-License-Identifier: GPL-3.0-only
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
import app.msime.android.keyboard.OneHanded
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import kotlin.math.roundToInt

private const val ACTIVE_BLOCK_DP = 36f
private const val ACTIVE_RADIUS_DP = 10f
private const val EMOJI_BLOCK_DP = 32f
private const val SEPARATOR_WIDTH_DP = 1.5f
private const val SEPARATOR_HEIGHT_DP = 23f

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
    private var menu: ImageButton? = null
    private var emoji: ImageButton? = null
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val separatorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var activeTint: Int? = null
    private var baseTint = 0
    private var stateful = emptyList<Pair<ToolbarTool, ImageButton>>()

    val tools: List<ToolbarTool> get() = stateful.map { it.first }

    init {
        setWillNotDraw(false)
    }

    fun show(tools: List<ToolbarTool>, tint: Int, states: ToolStates) {
        val palette = ThemeManager.keyboardPalette(context)
        activePaint.color = ThemeManager.toolbarActiveColor(context)
        emojiPaint.color = palette.altKeyBackground
        separatorPaint.color = palette.divider
        separatorPaint.strokeWidth = Ui.dp(context, SEPARATOR_WIDTH_DP).toFloat()
        val design = ThemeManager.keyboardSkin(context)
        activeTint = design?.let { ThemeManager.keyboardPalette(context).activeBackground }
        baseTint = tint
        val fixed = addButton(tint) { listener?.onTool(ToolbarTool.EMOJI) }
        fixed.setImageDrawable(ToolDrawable(context, ToolbarTool.EMOJI.face(states).icon))
        fixed.contentDescription = context.getString(R.string.tool_emoji)
        emoji = fixed
        stateful = tools.filter { it != ToolbarTool.EMOJI }.map { tool ->
            tool to addButton(tint) { listener?.onTool(tool) }
        }
        update(states)
        val over = addButton(tint) { listener?.onMenu() }
        over.setImageResource(R.drawable.ic_material_more_horiz)
        over.contentDescription = context.getString(R.string.tool_menu)
        menu = over
        listOfNotNull(flagged, pinned).forEach {
            it.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        }
        arrange()
    }

    private fun arrange() {
        removeAllViews()
        emoji?.let(::addView)
        stateful.forEach { addView(it.second) }
        flagged?.let(::addView)
        menu?.let(::addView)
        pinned?.let(::addView)
    }

    fun update(states: ToolStates) {
        stateful.forEach { (tool, button) -> wear(button, tool, states) }
        invalidate()
    }

    private fun wear(button: ImageButton, tool: ToolbarTool, states: ToolStates) {
        button.contentDescription = tool.spoken(context, states)
        button.isSelected = tool == ToolbarTool.ONE_HANDED && states.oneHanded != OneHanded.OFF
        button.setColorFilter(activeTint?.takeIf { button.isSelected } ?: baseTint, PorterDuff.Mode.SRC_IN)
        val icon = tool.face(states).icon
        val worn = button.drawable as? ToolDrawable
        if (worn?.icon == icon) return
        val next = ToolDrawable(context, icon)
        button.setImageDrawable(next)
        worn?.let(next::swapFrom)
    }

    fun pin(button: ImageButton?) {
        if (button === pinned) return
        pinned = button
        if (button == null) return
        button.scaleType = ImageView.ScaleType.CENTER
        arrange()
    }

    fun flag(button: ImageButton?) {
        if (button === flagged) return
        flagged = button
        if (button == null) return
        button.scaleType = ImageView.ScaleType.CENTER
        button.editsOnLongPress()
        arrange()
    }

    private fun addButton(tint: Int, onClick: () -> Unit): ImageButton {
        val button = ImageButton(context)
        button.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        button.scaleType = ImageView.ScaleType.CENTER
        button.setBackgroundResource(android.R.drawable.list_selector_background)
        button.setOnClickListener { onClick() }
        button.editsOnLongPress()
        return button
    }

    private fun View.editsOnLongPress() {
        setOnLongClickListener {
            listener?.onEdit()
            true
        }
    }

    private fun trailingCount(): Int = listOfNotNull(flagged, menu, pinned).size

    private fun geometry(width: Int) = ToolbarGeometry(
        width.toFloat(),
        childCount,
        resources.displayMetrics.density,
        trailing = trailingCount()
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
        val emojiHalf = Ui.dp(context, EMOJI_BLOCK_DP) / 2f
        if (childCount > 0) {
            val x = cells.center(0)
            val y = height / 2f
            canvas.drawRoundRect(
                x - emojiHalf,
                y - emojiHalf,
                x + emojiHalf,
                y + emojiHalf,
                emojiHalf,
                emojiHalf,
                emojiPaint
            )
        }
        for (slot in 1 until childCount) {
            if (!getChildAt(slot).isSelected) continue
            val x = cells.center(slot)
            val y = height / 2f
            canvas.drawRoundRect(x - half, y - half, x + half, y + half, radius, radius, activePaint)
        }
        val leading = childCount - trailingCount()
        if (leading > 0 && leading < childCount) {
            val x = (cells.center(leading - 1) + cells.center(leading)) / 2f
            val halfH = Ui.dp(context, SEPARATOR_HEIGHT_DP) / 2f
            val y = height / 2f
            canvas.drawLine(x, y - halfH, x, y + halfH, separatorPaint)
        }
        super.dispatchDraw(canvas)
    }
}
