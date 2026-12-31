/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import android.content.res.Configuration
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.PanelView
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintPanel

class UnifiedPanelView(context: Context, onTab: (PanelTab) -> Unit) : LinearLayout(context) {
    private val sideways = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val picker = PanelView(context, sideways)

    private val tabs = LinearLayout(context)
    private val tabViews = PanelTab.entries.associateWith { tab ->
        TextView(context).apply {
            setText(title(tab))
            gravity = Gravity.CENTER
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE.toFloat())
            minWidth = dp(44)
            setOnClickListener { onTab(tab) }
        }
    }
    private val notice = TextView(context)
    private var selected = PanelTab.EMOJI

    init {
        val column = if (sideways) LinearLayout(context).also { it.orientation = VERTICAL } else this
        column.orientation = VERTICAL
        for (view in tabViews.values) {
            val share = if (sideways) maxOf(SHORT_TITLE, view.text.length) else 1
            tabs.addView(view, LinearLayout.LayoutParams(0, dp(TAB_HEIGHT_BUTTON), share.toFloat()))
            if (sideways) shrinkToFit(view)
        }
        tabs.gravity = Gravity.CENTER_VERTICAL
        if (!sideways) tabs.setPadding(dp(8), 0, dp(8), 0)
        column.addView(
            tabs,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(if (sideways) TAB_HEIGHT_BUTTON else TAB_HEIGHT)
            )
        )
        notice.gravity = Gravity.CENTER
        notice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        val content = FrameLayout(context)
        for (child in listOf(picker, notice)) content.addView(child, fill())
        column.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        if (sideways) standColumns(column)
        applyColors()
    }

    private fun shrinkToFit(title: TextView) {
        title.isSingleLine = false
        title.maxLines = 1
        title.setAutoSizeTextTypeUniformWithConfiguration(SMALLEST_TITLE, TITLE, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    private fun standColumns(middle: View) {
        orientation = HORIZONTAL
        addView(picker.categories, LinearLayout.LayoutParams(dp(CATEGORY_WIDTH), ViewGroup.LayoutParams.MATCH_PARENT))
        addView(middle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(picker.actionKeys, LinearLayout.LayoutParams(dp(ACTION_WIDTH), ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun select(tab: PanelTab) {
        selected = tab
        styleTabs()
    }

    fun showGrid(categories: List<String>, category: Int, items: List<String>, fromBottom: Boolean = false) {
        picker.setTabs(categories.ifEmpty { null }, category)
        picker.setContent(context.getString(title(selected)), items, null, fromBottom)
        notice.setText(if (selected == PanelTab.RECENT) R.string.panel_recent_empty else R.string.panel_empty)
        notice.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    fun keepingPage(redraw: () -> Unit) {
        val page = picker.page
        redraw()
        picker.page = page
    }

    fun refreshColors() {
        picker.refreshColors()
        applyColors()
    }

    private fun applyColors() {
        val palette = ThemeManager.keyboardPalette(context)
        paintPanel(palette.keyboardColor)
        notice.setTextColor(palette.candidateComment)
        styleTabs()
    }

    private fun styleTabs() {
        val palette = ThemeManager.keyboardPalette(context)
        for ((tab, view) in tabViews) {
            val chosen = tab == selected
            view.isSelected = chosen
            view.setTextColor(if (chosen) palette.candidateText else palette.candidateComment)
            view.typeface = ThemeManager.keyboardTypeface(context, chosen)
            view.background = if (chosen) {
                val inset = dp((TAB_HEIGHT_BUTTON - TAB_RADIUS_DP * 2) / 2)
                android.graphics.drawable.InsetDrawable(
                    rounded(palette.altKeyBackground, TAB_RADIUS_DP),
                    0,
                    inset,
                    0,
                    inset
                )
            } else {
                null
            }
        }
    }

    private fun rounded(color: Int, radiusDp: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
    }

    private fun title(tab: PanelTab): Int = when (tab) {
        PanelTab.RECENT -> R.string.panel_tab_recent
        PanelTab.EMOJI -> R.string.panel_tab_emoji
        PanelTab.KAOMOJI -> R.string.panel_tab_kaomoji
        PanelTab.SYMBOL -> R.string.panel_tab_symbol
    }

    private fun fill() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun dp(value: Int): Int = Math.round(value * resources.displayMetrics.density)

    private companion object {
        const val TAB_HEIGHT = 52
        const val TAB_HEIGHT_BUTTON = 40
        const val TAB_RADIUS_DP = 17
        const val TITLE = 14
        const val SMALLEST_TITLE = 10
        const val SHORT_TITLE = 3
        const val CATEGORY_WIDTH = 56
        const val ACTION_WIDTH = 64
    }
}
