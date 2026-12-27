/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Clipboard window adapted from fcitx5-android input/clipboard/ClipboardUi.kt,
 * ClipboardEntryUi.kt and ClipboardStateMachine.kt.
 */
package app.msime.android.clipboard

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintPanel

class ClipboardPanel(context: Context) : LinearLayout(context) {
    interface Listener {
        fun onEntryTap(text: String)
        fun onEntryLongPress(text: String)
        fun onDeleteAll()
        fun onTurnOn()
        fun onClose()
        fun onBackspace()
        fun onSpace()
        fun onEnter()
        fun onBackToKeyboard()
    }

    private var colorBg = 0
    private var colorEntry = 0
    private var colorText = 0
    private var colorHint = 0
    private var colorAccent = 0
    private var colorDivider = 0
    private var regular: Typeface = Typeface.DEFAULT
    private var medium: Typeface = Typeface.DEFAULT_BOLD

    private val titleView: TextView
    private val deleteAllView: TextView
    private val closeView: TextView
    private val scroll: ScrollView
    private val list: LinearLayout
    private val emptyView: TextView
    private val turnOnView: TextView
    private var off = false
    private var keptWhileOff = false
    private val actionBar: LinearLayout

    private var listener: Listener? = null
    private val entries = ArrayList<ClipboardHistory.Entry>()

    init {
        applyPalette(context)
        orientation = VERTICAL
        paintPanel(colorBg)

        val header = LinearLayout(context)
        header.orientation = HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(14f), 0, dp(8f), 0)
        titleView = TextView(context)
        titleView.text = context.getString(R.string.clipboard_title)
        titleView.setTextColor(colorText)
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        titleView.typeface = medium
        header.addView(titleView, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        deleteAllView = TextView(context)
        deleteAllView.text = context.getString(R.string.clipboard_clear)
        deleteAllView.setTextColor(colorAccent)
        deleteAllView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        deleteAllView.setPadding(dp(10f), 0, dp(10f), 0)
        deleteAllView.gravity = Gravity.CENTER
        deleteAllView.minWidth = dp(48f)
        deleteAllView.minHeight = dp(44f)
        deleteAllView.setOnClickListener { listener?.onDeleteAll() }
        header.addView(deleteAllView)
        closeView = TextView(context)
        closeView.text = context.getString(R.string.panel_collapse)
        closeView.setTextColor(colorAccent)
        closeView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        closeView.setPadding(dp(10f), 0, dp(10f), 0)
        closeView.gravity = Gravity.CENTER
        closeView.minWidth = dp(48f)
        closeView.minHeight = dp(44f)
        closeView.setOnClickListener { listener?.onClose() }
        header.addView(closeView)
        addView(header, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44f)))

        val divider = View(context)
        divider.setBackgroundColor(colorDivider)
        addView(divider, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, dp(1f))))

        scroll = ScrollView(context)
        list = LinearLayout(context)
        list.orientation = VERTICAL
        list.setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
        scroll.addView(
            list,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        emptyView = TextView(context)
        emptyView.text = context.getString(R.string.clipboard_empty)
        emptyView.setTextColor(colorHint)
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        emptyView.typeface = regular
        emptyView.gravity = Gravity.CENTER
        emptyView.setLineSpacing(0f, 1.3f)
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(emptyView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        turnOnView = TextView(context)
        turnOnView.text = context.getString(R.string.clipboard_turn_on)
        turnOnView.setTextColor(colorAccent)
        turnOnView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        turnOnView.typeface = medium
        turnOnView.gravity = Gravity.CENTER
        turnOnView.setPadding(dp(16f), dp(10f), dp(16f), dp(10f))
        turnOnView.visibility = View.GONE
        turnOnView.setOnClickListener { listener?.onTurnOn() }
        turnOnView.minHeight = dp(44f)
        addView(
            turnOnView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        actionBar = LinearLayout(context)
        actionBar.orientation = HORIZONTAL
        actionBar.setPadding(dp(6f), dp(2f), dp(6f), dp(4f))
        actionBar.gravity = Gravity.CENTER_VERTICAL
        addView(actionBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50f)))
        buildActionBar()
    }

    private fun buildActionBar() {
        actionBar.removeAllViews()
        addActionButton("ABC", 1.1f) { listener?.onBackToKeyboard() }
        addActionButton(context.getString(R.string.panel_delete), 1.2f) { listener?.onBackspace() }
        addActionButton(context.getString(R.string.panel_space), 2.6f) { listener?.onSpace() }
        addActionButton(context.getString(R.string.panel_enter), 1.2f) { listener?.onEnter() }
    }

    private fun addActionButton(label: String, weight: Float, action: () -> Unit) {
        val tv = TextView(context)
        tv.text = label
        tv.setTextColor(colorText)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        tv.typeface = medium
        tv.gravity = Gravity.CENTER
        val bg = GradientDrawable()
        bg.setColor(colorEntry)
        bg.cornerRadius = dp(8f).toFloat()
        tv.background = bg
        tv.setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
        lp.setMargins(dp(4f), 0, dp(4f), 0)
        actionBar.addView(tv, lp)
    }

    fun embed() {
        titleView.visibility = View.INVISIBLE
        closeView.visibility = View.GONE
    }

    fun hideActionKeys() {
        actionBar.visibility = View.GONE
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun refreshColors() {
        applyPalette(context)
        paintPanel(colorBg)
        titleView.setTextColor(colorText)
        deleteAllView.setTextColor(colorAccent)
        closeView.setTextColor(colorAccent)
        emptyView.setTextColor(colorHint)
        turnOnView.setTextColor(colorAccent)
        buildActionBar()
        render()
        titleView.typeface = medium
        emptyView.typeface = regular
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        colorBg = pal.keyboardColor
        colorEntry = pal.clipboardEntry
        colorText = pal.keyText
        colorHint = pal.candidateComment
        colorAccent = pal.activeBackground
        colorDivider = pal.divider
        regular = ThemeManager.keyboardTypeface(context, false)
        medium = ThemeManager.keyboardTypeface(context, true)
    }

    fun setEntries(listEntries: List<ClipboardHistory.Entry>?) {
        off = false
        entries.clear()
        if (listEntries != null) entries.addAll(listEntries)
        render()
    }

    fun showOff(holdsHistory: Boolean) {
        off = true
        keptWhileOff = holdsHistory
        entries.clear()
        render()
    }

    private fun render() {
        emptyView.text = context.getString(if (off) R.string.clipboard_off else R.string.clipboard_empty)
        turnOnView.visibility = if (off) View.VISIBLE else View.GONE
        list.removeAllViews()
        val empty = entries.isEmpty()
        scroll.visibility = if (empty) View.GONE else View.VISIBLE
        emptyView.visibility = if (empty) View.VISIBLE else View.GONE
        deleteAllView.visibility = if (empty && !(off && keptWhileOff)) View.GONE else View.VISIBLE
        for (entry in entries) {
            val row = TextView(context)
            row.text = if (entry.pinned) context.getString(R.string.clipboard_pinned, entry.text) else entry.text
            row.setTextColor(colorText)
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            row.typeface = regular
            row.maxLines = 4
            row.ellipsize = TextUtils.TruncateAt.END
            row.setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            val bg = GradientDrawable()
            bg.setColor(colorEntry)
            bg.cornerRadius = dp(10f).toFloat()
            row.background = bg
            row.setOnClickListener { listener?.onEntryTap(entry.text) }
            row.setOnLongClickListener {
                listener?.onEntryLongPress(entry.text)
                true
            }
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, dp(2f), 0, dp(2f))
            list.addView(row, lp)
        }
    }

    private fun dp(value: Float): Int = Math.round(value * resources.displayMetrics.density)
}
