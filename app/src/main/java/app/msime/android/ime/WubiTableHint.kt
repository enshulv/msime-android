/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.home.WUBI_TABLE_NAMES
import app.msime.android.home.WubiTablesActivity
import app.msime.android.theme.ThemeManager

private const val ROW_DP = 48f
private const val INSET_DP = 16f
private const val TEXT_SP = 15f

class WubiTableHint(private val context: Context, private val missing: () -> Int?) : KeyboardFeature {
    private class Views(val row: View, val message: TextView, val action: TextView, val close: ImageButton)

    private var views: Views? = null
    private val dismissed = HashSet<Int>()

    override fun attached(root: View) {
        val column: LinearLayout = root.findViewById(R.id.panel_root)
        val themed = column.context
        val density = themed.resources.displayMetrics.density
        val height = (ROW_DP * density).toInt()
        val inset = (INSET_DP * density).toInt()

        fun text() = TextView(themed).apply {
            gravity = Gravity.CENTER_VERTICAL
            setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP)
        }

        val message = text().apply { setPadding(inset, 0, inset / 2, 0) }
        val action = text().apply {
            setText(R.string.wubi_hint_action)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(inset / 2, 0, inset / 2, 0)
            minWidth = height
        }
        val close = ImageButton(themed).apply {
            setImageResource(R.drawable.ic_close)
            setBackgroundResource(android.R.drawable.list_selector_background)
            contentDescription = themed.getString(R.string.wubi_hint_close)
        }
        val row = LinearLayout(themed).apply {
            id = R.id.wubi_table_hint
            visibility = View.GONE
            addView(message, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            addView(action, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, height))
            addView(close, LinearLayout.LayoutParams(height, height))
        }
        val open = View.OnClickListener {
            context.startActivity(
                Intent(context, WubiTablesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        message.setOnClickListener(open)
        action.setOnClickListener(open)
        close.setOnClickListener {
            missing()?.let(dismissed::add)
            render()
        }
        column.addView(row, 0, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
        views = Views(row, message, action, close)
        render()
    }

    override fun inputStarted(info: android.view.inputmethod.EditorInfo?, restarting: Boolean) = render()

    override fun viewUpdated() = render()

    private fun render() {
        val views = views ?: return
        val version = missing()?.takeUnless { it in dismissed }
        if (version == null) {
            views.row.visibility = View.GONE
            return
        }
        val themed = views.row.context
        val palette = ThemeManager.keyboardPalette(themed)
        views.message.text =
            themed.getString(R.string.wubi_hint_missing, themed.getString(WUBI_TABLE_NAMES[version]))
        views.message.setTextColor(palette.candidateText)
        views.action.setTextColor(palette.candidateText)
        views.close.imageTintList = ColorStateList.valueOf(palette.icon)
        views.row.visibility = View.VISIBLE
    }
}
