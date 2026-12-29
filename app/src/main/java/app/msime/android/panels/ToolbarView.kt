/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import android.graphics.PorterDuff
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.util.AttributeSet
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import app.msime.android.R
import app.msime.android.keyboard.OneHanded
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui

private const val MENU_DP = 46
private const val FOLD_DP = 48
private const val FLAG_DP = 44
private const val MIN_CELL_DP = 44
private const val WORD_GAP_DP = 22
private const val ACTIVE_INSET_DP = 6

class ToolbarView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    interface Listener {
        fun onMenu()
        fun onTool(tool: ToolbarTool)
        fun onEdit()
    }

    var listener: Listener? = null
    private val row = LinearLayout(context)
    private val scroller = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(row, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
    }
    private var pinned: ImageButton? = null
    private var flagged: ImageButton? = null
    private var activeTint: Int? = null
    private var activeFill = 0
    private var baseTint = 0
    private var stateful = emptyList<Pair<ToolbarTool, ImageButton>>()

    val tools: List<ToolbarTool> get() = stateful.map { it.first }

    init {
        orientation = HORIZONTAL
        addView(scroller, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
    }

    fun show(tools: List<ToolbarTool>, tint: Int, states: ToolStates) {
        removeAllViews()
        row.removeAllViews()
        activeFill = ThemeManager.toolbarActiveColor(context)
        val design = ThemeManager.keyboardSkin(context)
        activeTint = design?.let { ThemeManager.keyboardPalette(context).activeBackground }
        baseTint = tint
        val menu = button(tint) { listener?.onMenu() }
        menu.setImageResource(R.drawable.ic_grid_4)
        menu.contentDescription = context.getString(R.string.tool_menu)
        addView(menu, cell(MENU_DP))
        addView(scroller, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        scroller.scrollTo(0, 0)
        stateful = tools.map { tool -> tool to button(tint) { listener?.onTool(tool) } }
        stateful.forEach { (_, button) -> row.addView(button, cell(LayoutParams.WRAP_CONTENT)) }
        update(states)
        pinned?.let { addPinned(it, tint) }
        flagged?.let { addFlagged(it, tint) }
        if (ToolbarTool.HIDE in tools) return
        val fold = button(tint) { listener?.onTool(ToolbarTool.HIDE) }
        fold.setImageResource(R.drawable.ic_material_expand_more)
        fold.contentDescription = context.getString(R.string.tool_hide)
        addView(fold, cell(FOLD_DP))
    }

    fun update(states: ToolStates) {
        stateful.forEach { (tool, button) -> wear(button, tool, states) }
    }

    private fun wear(button: ImageButton, tool: ToolbarTool, states: ToolStates) {
        button.contentDescription = tool.spoken(context, states)
        button.isSelected = tool == ToolbarTool.ONE_HANDED && states.oneHanded != OneHanded.OFF
        button.setColorFilter(activeTint?.takeIf { button.isSelected } ?: baseTint, PorterDuff.Mode.SRC_IN)
        button.background = face(button.isSelected)
        padded(button)
        val icon = ToolIcon.Word(tool.word(states))
        val worn = button.drawable as? ToolDrawable
        if (worn?.icon == icon) return
        val next = ToolDrawable(context, icon)
        button.setImageDrawable(next)
        worn?.let(next::swapFrom)
    }

    fun pin(button: ImageButton?) {
        if (button === pinned) return
        pinned?.let(row::removeView)
        pinned = button
        if (button != null) addPinned(button, baseTint)
    }

    fun flag(button: ImageButton?) {
        if (button === flagged) return
        flagged?.let(::removeView)
        flagged = button
        if (button != null) addFlagged(button, baseTint)
    }

    private fun addPinned(button: ImageButton, tint: Int) {
        button.scaleType = ImageView.ScaleType.CENTER
        button.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        padded(button)
        row.addView(button, cell(LayoutParams.WRAP_CONTENT))
    }

    private fun addFlagged(button: ImageButton, tint: Int) {
        button.scaleType = ImageView.ScaleType.CENTER
        button.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        button.editsOnLongPress()
        val before = indexOfChild(scroller) + 1
        addView(button, before, cell(FLAG_DP))
    }

    private fun dp(value: Int) = Ui.dp(context, value.toFloat())

    private fun cell(width: Int) = LayoutParams(
        if (width == LayoutParams.WRAP_CONTENT) width else dp(width),
        LayoutParams.MATCH_PARENT
    )

    private fun padded(button: ImageButton) {
        button.minimumWidth = dp(MIN_CELL_DP)
        val side = dp(WORD_GAP_DP) / 2
        button.setPadding(side, 0, side, 0)
    }

    private fun face(active: Boolean): Drawable? {
        val pressed = context.getDrawable(android.R.drawable.list_selector_background) ?: return null
        if (!active) return pressed
        val block = GradientDrawable().apply {
            setColor(activeFill)
            cornerRadius = dp(ThemeManager.keyRadiusDp(context)).toFloat()
        }
        val inset = dp(ACTIVE_INSET_DP)
        return LayerDrawable(arrayOf(InsetDrawable(block, 0, inset, 0, inset), pressed))
    }

    private fun button(tint: Int, onClick: () -> Unit): ImageButton {
        val button = ImageButton(context)
        button.setColorFilter(tint, PorterDuff.Mode.SRC_IN)
        button.scaleType = ImageView.ScaleType.CENTER
        button.background = face(false)
        padded(button)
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
}
