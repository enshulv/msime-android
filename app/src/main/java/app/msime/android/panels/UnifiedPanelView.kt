/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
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
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.core.PanelView
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager

class UnifiedPanelView(context: Context, onTab: (PanelTab) -> Unit) : LinearLayout(context) {
    private val sideways = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val picker = PanelView(context, sideways)
    val clips = ClipboardPanel(context)

    private val tabs = LinearLayout(context)
    private val tabViews = PanelTab.entries.associateWith { tab ->
        TextView(context).apply {
            setText(title(tab))
            gravity = Gravity.CENTER
            isSingleLine = true
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TITLE.toFloat())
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
            tabs.addView(view, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, share.toFloat()))
            if (sideways) shrinkToFit(view)
        }
        column.addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(TAB_HEIGHT)))
        clips.embed()
        notice.gravity = Gravity.CENTER
        notice.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        val content = FrameLayout(context)
        for (child in listOf(picker, clips, notice)) content.addView(child, fill())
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
        clips.hideActionKeys()
        addView(picker.categories, LinearLayout.LayoutParams(dp(CATEGORY_WIDTH), ViewGroup.LayoutParams.MATCH_PARENT))
        addView(middle, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        addView(picker.actionKeys, LinearLayout.LayoutParams(dp(ACTION_WIDTH), ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun select(tab: PanelTab) {
        selected = tab
        val clipboard = tab == PanelTab.CLIPBOARD
        picker.visibility = if (clipboard) View.GONE else View.VISIBLE
        clips.visibility = if (clipboard) View.VISIBLE else View.GONE
        if (sideways && clipboard) picker.categories.visibility = View.GONE
        styleTabs()
    }

    fun showGrid(categories: List<String>, category: Int, items: List<String>) {
        picker.setPageColumns(if (selected == PanelTab.KAOMOJI) KAOMOJI_COLUMNS else COLUMNS)
        picker.setTabs(categories.ifEmpty { null }, category)
        picker.setContent(context.getString(title(selected)), items, null)
        notice.setText(if (selected == PanelTab.RECENT) R.string.panel_recent_empty else R.string.panel_empty)
        notice.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    fun keepingPage(redraw: () -> Unit) {
        val page = picker.page
        redraw()
        picker.page = page
    }

    fun hideNotice() {
        notice.visibility = View.GONE
    }

    fun refreshColors() {
        picker.refreshColors()
        clips.refreshColors()
        applyColors()
    }

    private fun applyColors() {
        val palette = ThemeManager.keyboardPalette(context)
        setBackgroundColor(palette.keyboardColor)
        notice.setTextColor(palette.candidateComment)
        styleTabs()
    }

    private fun styleTabs() {
        val palette = ThemeManager.keyboardPalette(context)
        for ((tab, view) in tabViews) {
            view.isSelected = tab == selected
            view.setTextColor(if (tab == selected) palette.activeBackground else palette.candidateText)
            view.typeface = if (tab == selected) Fonts.medium(context) else Fonts.regular(context)
        }
    }

    private fun title(tab: PanelTab): Int = when (tab) {
        PanelTab.RECENT -> R.string.panel_tab_recent
        PanelTab.EMOJI -> R.string.panel_tab_emoji
        PanelTab.KAOMOJI -> R.string.panel_tab_kaomoji
        PanelTab.SYMBOL -> R.string.panel_tab_symbol
        PanelTab.CLIPBOARD -> R.string.panel_tab_clipboard
    }

    private fun fill() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun dp(value: Int): Int = Math.round(value * resources.displayMetrics.density)

    private companion object {
        const val TAB_HEIGHT = 44
        const val TITLE = 14
        const val SMALLEST_TITLE = 10
        const val SHORT_TITLE = 3
        const val CATEGORY_WIDTH = 56
        const val ACTION_WIDTH = 64
        const val COLUMNS = 6
        const val KAOMOJI_COLUMNS = 3
    }
}
