/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Full-page menu shown in place of the keyboard area (toolbar grid button).
 */
package app.msime.android.core

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintPanel

class MenuPanel(context: Context) : LinearLayout(context) {
    class Item(
        @JvmField val title: String,
        @JvmField val subtitle: String?,
        @JvmField val icon: Int = 0,
        @JvmField val label: String = title,
        @JvmField val drawing: Drawable? = null,
        @JvmField val chosen: Boolean = false,
        @JvmField val on: Boolean = false,
        @JvmField val action: () -> Unit
    )

    private var colorBg = 0
    private var colorText = 0
    private var colorHint = 0
    private var colorAccent = 0
    private var colorOnAccent = 0
    private var colorCard = 0
    private var colorPressed = 0
    private var colorBack = 0
    private var regular: Typeface = Typeface.DEFAULT
    private var medium: Typeface = Typeface.DEFAULT_BOLD

    private val titleView: TextView
    private val backView: ImageButton
    private val editView: ImageButton
    private val scroll: ScrollView
    private val grid: GridLayout
    private var onClose: (() -> Unit)? = null
    private var onBack: (() -> Unit)? = null
    private var onEdit: (() -> Unit)? = null
    private var tiles = false

    init {
        applyPalette(context)
        orientation = VERTICAL
        paintPanel(colorBg)

        val header = LinearLayout(context)
        header.orientation = HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(4f), 0, dp(4f), 0)
        backView = headerButton(R.drawable.ic_material_chevron_left, R.string.clipboard_back) {
            (onBack ?: onClose)?.invoke()
        }
        header.addView(backView, LinearLayout.LayoutParams(dp(HEADER_TOUCH), dp(HEADER_TOUCH)))
        titleView = TextView(context)
        titleView.text = context.getString(R.string.menu_panel_title)
        titleView.setTextColor(colorText)
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
        titleView.typeface = medium
        titleView.setPadding(dp(6f), 0, dp(6f), 0)
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        editView = headerButton(R.drawable.ic_tool_edit, R.string.chrome_edit_toolbar) { onEdit?.invoke() }
        editView.visibility = View.GONE
        header.addView(editView, LinearLayout.LayoutParams(dp(HEADER_TOUCH), dp(HEADER_TOUCH)))
        dressHeader()
        addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52f)))

        scroll = ScrollView(context)
        grid = GridLayout(context)
        grid.columnCount = FEWEST_COLUMNS
        scroll.addView(
            grid,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private val sideways: Boolean
        get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        fitColumns(MeasureSpec.getSize(widthMeasureSpec))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun headerButton(icon: Int, name: Int, action: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        contentDescription = context.getString(name)
        scaleType = ImageView.ScaleType.CENTER
        setPadding(0, 0, 0, 0)
        setOnClickListener { action() }
    }

    private fun dressHeader() {
        val circle = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(colorBack)
        }
        backView.background = pressable(InsetDrawable(circle, dp((HEADER_TOUCH - BACK_CIRCLE) / 2f)))
        editView.background = RippleDrawable(ColorStateList.valueOf(colorPressed), null, null)
        listOf(backView, editView).forEach { it.setColorFilter(colorText) }
    }

    private fun pressable(shape: Drawable) = RippleDrawable(ColorStateList.valueOf(colorPressed), shape, null)

    private fun fitColumns(width: Int) {
        val columns = when {
            !tiles -> if (sideways) maxOf(FEWEST_COLUMNS, width / dp(SIDEWAYS_CARD_WIDTH)) else FEWEST_COLUMNS
            sideways -> maxOf(TILE_COLUMNS, width / dp(SIDEWAYS_TILE_WIDTH))
            width < dp(NARROW_WIDTH) -> NARROW_TILE_COLUMNS
            else -> TILE_COLUMNS
        }
        if (grid.columnCount != columns) reflow(columns)
    }

    private fun reflow(columns: Int) {
        for (index in 0 until grid.childCount) {
            val child = grid.getChildAt(index)
            val placed = child.layoutParams as GridLayout.LayoutParams
            placed.rowSpec = GridLayout.spec(GridLayout.UNDEFINED)
            placed.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            child.layoutParams = placed
        }
        grid.columnCount = columns
    }

    fun setOnClose(onClose: (() -> Unit)?) {
        this.onClose = onClose
    }

    fun refreshColors() {
        applyPalette(context)
        paintPanel(colorBg)
        titleView.setTextColor(colorText)
        dressHeader()
        titleView.typeface = medium
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        colorBg = pal.keyboardColor
        colorText = pal.keyText
        colorHint = pal.candidateComment
        colorAccent = pal.activeBackground
        colorOnAccent = pal.activeForeground
        colorCard = pal.keyBackground
        colorPressed = pal.keyPressHighlight
        colorBack = pal.fn
        regular = ThemeManager.keyboardTypeface(context, false)
        medium = ThemeManager.keyboardTypeface(context, true)
    }

    fun setItems(
        items: List<Item>?,
        heading: Int = R.string.menu_panel_title,
        back: (() -> Unit)? = null,
        edit: (() -> Unit)? = null
    ) {
        titleView.setText(heading)
        onBack = back
        onEdit = edit
        editView.visibility = if (edit == null) View.GONE else View.VISIBLE
        grid.removeAllViews()
        if (items == null) return
        tiles = items.isNotEmpty() && items.all { it.icon != 0 || it.drawing != null }
        if (tiles) return addTiles(items)
        grid.columnCount = FEWEST_COLUMNS
        val edge = dp(if (sideways) 4f else 8f)
        val margin = dp(if (sideways) 2f else 4f)
        val inset = dp(if (sideways) 2f else 8f)
        val cardHeight = dp(if (sideways) 44f else 64f)
        val rim = if (sideways) margin else edge
        grid.setPadding(edge, rim, edge, rim)
        for (item in items) {
            val card = LinearLayout(context)
            card.orientation = VERTICAL
            card.gravity = Gravity.CENTER_VERTICAL
            card.setPadding(dp(14f), inset, dp(14f), inset)
            card.minimumHeight = cardHeight
            card.background = rounded().apply { if (item.chosen) setColor(colorAccent) }
            card.isSelected = item.chosen
            card.isClickable = true
            card.isFocusable = true

            val title = TextView(context)
            title.text = item.title
            title.setTextColor(if (item.chosen) colorOnAccent else colorText)
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            title.typeface = medium
            title.isSingleLine = true
            card.addView(title)

            if (!item.subtitle.isNullOrEmpty()) {
                val sub = TextView(context)
                sub.text = item.subtitle
                sub.setTextColor(colorHint)
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                sub.typeface = regular
                sub.isSingleLine = true
                card.addView(sub)
            }
            card.setOnClickListener { item.action() }

            place(card, margin, margin)
        }
    }

    private fun addTiles(items: List<Item>) {
        val inset = dp(2f)
        val across = if (sideways) inset else dp(4f)
        val down = if (sideways) inset else dp(5f)
        val edge = dp(12f) - across
        grid.setPadding(edge, if (sideways) inset else 0, edge, if (sideways) inset else dp(5f))
        for (item in items) {
            val tile = LinearLayout(context)
            tile.orientation = VERTICAL
            tile.gravity = Gravity.CENTER_HORIZONTAL
            if (sideways) tile.setPadding(inset, inset, inset, inset)
            tile.minimumHeight = dp(if (sideways) 44f else 56f)
            tile.isClickable = true
            tile.isFocusable = true
            val spoken = item.subtitle?.takeIf { it.isNotEmpty() }
                ?.let { context.getString(R.string.menu_spoken, item.title, it) }
                ?: item.title
            tile.contentDescription =
                if (item.chosen) context.getString(R.string.keyboard_current, spoken) else spoken
            if (item.chosen || item.on) tile.isSelected = true

            val icon = ImageView(context)
            item.drawing?.let(icon::setImageDrawable) ?: icon.setImageResource(item.icon)
            icon.setColorFilter(colorText)
            icon.scaleType = ImageView.ScaleType.CENTER
            icon.setPadding(dp(7f), dp(7f), dp(7f), dp(7f))
            val lit = item.chosen || item.on
            icon.background = pressable(
                rounded().apply {
                    cornerRadius = dp(if (item.on && !sideways) ON_RADIUS else TILE_RADIUS).toFloat()
                    if (lit) setColor(colorAccent)
                }
            )
            val iconParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(if (sideways) 30f else 46f)
            )
            tile.addView(icon, iconParams)
            if (lit) icon.setColorFilter(colorOnAccent)

            val name = TextView(context)
            name.text = item.label
            name.setTextColor(colorHint)
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            name.typeface = regular
            name.gravity = Gravity.CENTER
            name.includeFontPadding = false
            name.maxLines = 1
            val nameParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            nameParams.topMargin = dp(5f)
            tile.addView(name, nameParams)
            tile.setOnClickListener { item.action() }
            place(tile, across, down)
        }
    }

    private fun rounded() = GradientDrawable().apply {
        setColor(colorCard)
        cornerRadius = dp(14f).toFloat()
    }

    private fun place(view: View, across: Int, down: Int) {
        val lp = GridLayout.LayoutParams()
        lp.width = 0
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
        lp.setMargins(across, down, across, down)
        grid.addView(view, lp)
    }

    private fun dp(value: Float): Int = Math.round(value * resources.displayMetrics.density)

    private companion object {
        const val HEADER_TOUCH = 48f
        const val BACK_CIRCLE = 32f
        const val TILE_RADIUS = 16f
        const val ON_RADIUS = 23f
        const val FEWEST_COLUMNS = 2
        const val SIDEWAYS_CARD_WIDTH = 200f
        const val SIDEWAYS_TILE_WIDTH = 96f
        const val NARROW_WIDTH = 360f
        const val NARROW_TILE_COLUMNS = 3
        const val TILE_COLUMNS = 4
    }
}
