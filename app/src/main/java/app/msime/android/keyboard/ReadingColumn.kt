/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager

class ReadingColumn @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ScrollView(context, attrs) {
    class Item(val label: String, val description: String)

    private val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var shown: List<String> = emptyList()
    var onPick: (Int) -> Unit = {}

    init {
        isVerticalScrollBarEnabled = false
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        refreshColors()
    }

    fun show(items: List<Item>) {
        val labels = items.map(Item::label)
        if (labels == shown) return
        shown = labels
        list.removeAllViews()
        val height = Math.round(ITEM_HEIGHT_DP * resources.displayMetrics.density)
        items.forEachIndexed { index, item ->
            val view = TextView(context)
            view.text = item.label
            view.contentDescription = item.description
            view.gravity = Gravity.CENTER
            view.textSize = TEXT_SP
            view.typeface = Fonts.regular(context)
            view.isClickable = true
            view.isFocusable = true
            view.setOnClickListener { onPick(index) }
            list.addView(view, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height))
        }
        applyTextColor()
        scrollTo(0, 0)
    }

    fun refreshColors() {
        val palette = ThemeManager.keyboardPalette(context)
        setBackgroundColor(palette.altKeyBackground)
        applyTextColor()
    }

    private fun applyTextColor() {
        val color = ThemeManager.keyboardPalette(context).keyText
        for (i in 0 until list.childCount) (list.getChildAt(i) as TextView).setTextColor(color)
    }

    private companion object {
        const val ITEM_HEIGHT_DP = 44f
        const val TEXT_SP = 17f
    }
}
