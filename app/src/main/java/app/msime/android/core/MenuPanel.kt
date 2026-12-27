/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Full-page menu shown in place of the keyboard area (toolbar grid button).
 */
package app.msime.android.core

import android.content.Context
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintPanel

class MenuPanel(context: Context) : LinearLayout(context) {
    class Item(@JvmField val title: String, @JvmField val subtitle: String?, @JvmField val action: () -> Unit)

    private var colorBg = 0
    private var colorText = 0
    private var colorHint = 0
    private var colorAccent = 0
    private var colorCard = 0
    private var colorDivider = 0
    private var regular: Typeface = Typeface.DEFAULT
    private var medium: Typeface = Typeface.DEFAULT_BOLD

    private val titleView: TextView
    private val closeView: TextView
    private val divider: View
    private val scroll: ScrollView
    private val grid: GridLayout
    private var onClose: (() -> Unit)? = null

    init {
        applyPalette(context)
        orientation = VERTICAL
        paintPanel(colorBg)

        val header = LinearLayout(context)
        header.orientation = HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(14f), 0, dp(8f), 0)
        titleView = TextView(context)
        titleView.text = context.getString(R.string.menu_panel_title)
        titleView.setTextColor(colorText)
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        titleView.typeface = medium
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        closeView = TextView(context)
        closeView.text = context.getString(R.string.panel_collapse)
        closeView.setTextColor(colorAccent)
        closeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        closeView.setPadding(dp(10f), 0, dp(10f), 0)
        closeView.gravity = Gravity.CENTER
        closeView.minWidth = dp(48f)
        closeView.minHeight = dp(44f)
        closeView.setOnClickListener { onClose?.invoke() }
        header.addView(closeView)
        addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44f)))

        divider = View(context)
        divider.setBackgroundColor(colorDivider)
        addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(1f))))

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
        if (sideways) fitColumns(MeasureSpec.getSize(widthMeasureSpec))
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun fitColumns(width: Int) {
        val columns = maxOf(FEWEST_COLUMNS, width / dp(SIDEWAYS_CARD_WIDTH))
        if (grid.columnCount != columns) grid.columnCount = columns
    }

    fun setOnClose(onClose: (() -> Unit)?) {
        this.onClose = onClose
    }

    fun refreshColors() {
        applyPalette(context)
        paintPanel(colorBg)
        titleView.setTextColor(colorText)
        closeView.setTextColor(colorAccent)
        divider.setBackgroundColor(colorDivider)
        titleView.typeface = medium
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        colorBg = pal.keyboardColor
        colorText = pal.keyText
        colorHint = pal.candidateComment
        colorAccent = pal.activeBackground
        colorCard = pal.clipboardEntry
        colorDivider = pal.divider
        regular = ThemeManager.keyboardTypeface(context, false)
        medium = ThemeManager.keyboardTypeface(context, true)
    }

    fun setItems(items: List<Item>?) {
        grid.removeAllViews()
        if (items == null) return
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
            val bg = GradientDrawable()
            bg.setColor(colorCard)
            bg.cornerRadius = dp(12f).toFloat()
            card.background = bg
            card.isClickable = true
            card.isFocusable = true

            val title = TextView(context)
            title.text = item.title
            title.setTextColor(colorText)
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

            val lp = GridLayout.LayoutParams()
            lp.width = 0
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            lp.setMargins(margin, margin, margin, margin)
            grid.addView(card, lp)
        }
    }

    private fun dp(value: Float): Int = Math.round(value * resources.displayMetrics.density)

    private companion object {
        const val FEWEST_COLUMNS = 2
        const val SIDEWAYS_CARD_WIDTH = 200f
    }
}
