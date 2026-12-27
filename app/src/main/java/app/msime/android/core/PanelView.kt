/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Emoji / symbol picker adapted from fcitx5-android input/picker/
 * PickerLayout.kt, PickerTabsUi.kt, PickerPageUi.kt, PickerPaginationUi.kt.
 * Rewritten in Java as a self-contained panel with tabs, paged grid, swipe
 * paging and an embedded action row (ABC / delete / space / return).
 */
package app.msime.android.core

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.keyboard.fit
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintPanel

class PanelView(context: Context, private val sideways: Boolean = false) : LinearLayout(context) {
    interface Listener {
        fun onItemTap(index: Int, text: String)
        fun onItemLongPress(index: Int, text: String)
        fun onClose()
        fun onTabSelected(index: Int)
        fun onBackspace()
        fun onSpace()
        fun onEnter()
        fun onBackToKeyboard()
    }

    private var colorBg = 0
    private var colorText = 0
    private var colorDivider = 0
    private var colorTabInactive = 0
    private var colorKey = 0
    private var colorKeyText = 0
    private var selected: Pair<Int, Int>? = null
    private var regular: Typeface = Typeface.DEFAULT
    private var medium: Typeface = Typeface.DEFAULT_BOLD

    private val tabScroll: FrameLayout
    private val tabBar: LinearLayout
    private val tabViews = ArrayList<TextView>()
    private val pageView: PickerPageView
    private val actionBar: LinearLayout
    val categories: View get() = tabScroll
    val actionKeys: View get() = actionBar
    private var listener: Listener? = null
    private var selectedTab = 0

    init {
        applyPalette(context)
        orientation = VERTICAL
        paintPanel(colorBg)

        tabScroll = if (sideways) ScrollView(context) else HorizontalScrollView(context)
        tabScroll.isHorizontalScrollBarEnabled = false
        tabScroll.isVerticalScrollBarEnabled = false
        tabBar = LinearLayout(context)
        tabBar.orientation = if (sideways) VERTICAL else HORIZONTAL
        tabBar.gravity = Gravity.CENTER_VERTICAL
        if (!sideways) tabBar.setPadding(dp(6f), 0, dp(6f), 0)
        tabScroll.addView(tabBar)
        if (!sideways) addView(tabScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44f)))

        pageView = PickerPageView(context)
        addView(pageView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        actionBar = LinearLayout(context)
        actionBar.orientation = if (sideways) VERTICAL else HORIZONTAL
        if (!sideways) {
            actionBar.setPadding(dp(6f), dp(2f), dp(6f), dp(4f))
            actionBar.gravity = Gravity.CENTER_VERTICAL
            addView(actionBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50f)))
        }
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
        tv.setTextColor(colorKeyText)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        tv.typeface = medium
        tv.gravity = Gravity.CENTER
        val face = pill(colorKey, dp(8f))
        tv.background = if (sideways) InsetDrawable(face, 0, dp(2f), 0, dp(2f)) else face
        tv.setOnClickListener { action() }
        val lp = if (sideways) {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        } else {
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
        }
        lp.setMargins(dp(4f), 0, dp(4f), 0)
        actionBar.addView(tv, lp)
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun refreshColors() {
        applyPalette(context)
        paintPanel(colorBg)
        buildActionBar()
        updateTabColors()
        pageView.refreshColors()
        invalidate()
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        colorBg = pal.keyboardColor
        colorText = pal.candidateText
        colorDivider = pal.divider
        colorTabInactive = (colorText and 0x00FFFFFF) or 0xCC000000.toInt()
        colorKey = pal.altKeyBackground
        colorKeyText = pal.altKeyText
        selected = ThemeManager.selectedTab(context)
        regular = ThemeManager.keyboardTypeface(context, false)
        medium = ThemeManager.keyboardTypeface(context, true)
    }

    fun setPageColumns(columns: Int) {
        pageView.setColumns(columns)
    }

    fun setTabs(names: List<String>?, selected: Int) {
        tabViews.clear()
        tabBar.removeAllViews()
        selectedTab = selected
        tabScroll.visibility = if (names == null) View.GONE else View.VISIBLE
        if (names == null) return
        for (index in names.indices) {
            val tab = TextView(context)
            tab.text = names[index]
            tab.typeface = medium
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            tab.gravity = Gravity.CENTER
            val side = if (sideways) dp(2f) else dp(12f)
            tab.setPadding(side, dp(8f), side, dp(8f))
            tab.isSingleLine = true
            tab.minHeight = dp(44f)
            tab.minWidth = dp(44f)
            if (sideways) shrinkToFit(tab)
            tab.setOnClickListener {
                selectTab(index)
                listener?.onTabSelected(index)
            }
            tabBar.addView(
                tab,
                LinearLayout.LayoutParams(
                    if (sideways) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
                    if (sideways) dp(44f) else ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            tabViews.add(tab)
        }
        updateTabColors()
    }

    private fun shrinkToFit(name: TextView) {
        name.isSingleLine = false
        name.maxLines = 1
        name.setAutoSizeTextTypeUniformWithConfiguration(SMALLEST_NAME, NAME, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    fun selectTab(index: Int) {
        selectedTab = index
        updateTabColors()
    }

    private fun updateTabColors() {
        for (i in tabViews.indices) {
            val tab = tabViews[i]
            val marked = selected?.takeIf { i == selectedTab }
            tab.setTextColor(marked?.second ?: if (i == selectedTab) colorText else colorTabInactive)
            tab.typeface = if (i == selectedTab) medium else regular
            tab.background = marked?.let { pill(it.first, dp(8f)) }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun setContent(title: String, entries: List<String>?, notes: List<String>?) {
        pageView.setItems(entries, notes)
    }

    fun itemCount(): Int = pageView.itemCount()

    var page: Int
        get() = pageView.shownPage
        set(value) = pageView.turnTo(value)

    private fun dp(value: Float): Int = Math.round(value * resources.displayMetrics.density)

    private fun pill(color: Int, radius: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = radius.toFloat()
        return d
    }

    private companion object {
        const val CELL = 52f
        const val NAME = 14
        const val SMALLEST_NAME = 9
        const val FEWEST_COLUMNS = 3
        const val WIDE_CELL = 137f
        const val WIDE_ENTRY_COLUMNS = 3
    }

    private inner class PickerPageView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val items = ArrayList<String>()
        private val notes = ArrayList<String>()
        private val cells = ArrayList<RectF>()
        private val cellIndices = ArrayList<Int>()
        private var columns = 6
        private var wanted = 6
        private var rows = 4
        private var page = 0
        private var pageSize = 24
        private var pressedIndex = -1
        private var downX = 0f
        private var longPressFired = false
        private val mainHandler = Handler(Looper.getMainLooper())
        private val longPressRunnable = Runnable {
            val listener = listener
            if (pressedIndex >= 0 && pressedIndex < items.size && listener != null) {
                longPressFired = true
                listener.onItemLongPress(pressedIndex, items[pressedIndex])
            }
        }

        init {
            textPaint.textAlign = Paint.Align.CENTER
            linePaint.color = colorDivider
            refreshColors()
        }

        fun refreshColors() {
            linePaint.color = colorDivider
            indicatorPaint.color = colorText
            invalidate()
        }

        fun setColumns(columns: Int) {
            wanted = maxOf(FEWEST_COLUMNS, minOf(10, columns))
            fitColumns(width)
            recomputePageSize()
            invalidate()
        }

        fun setItems(entries: List<String>?, annotations: List<String>?) {
            items.clear()
            notes.clear()
            if (entries != null) items.addAll(entries)
            if (annotations != null) notes.addAll(annotations)
            page = 0
            invalidate()
        }

        fun itemCount(): Int = items.size

        val shownPage: Int get() = page

        fun turnTo(wanted: Int) {
            page = wanted.coerceIn(0, pageCount() - 1)
            invalidate()
        }

        fun pageCount(): Int = maxOf(1, (items.size + pageSize - 1) / pageSize)

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            rows = maxOf(1, Math.round((h - dp(6f)) / dp(46f)))
            fitColumns(w)
            recomputePageSize()
        }

        private fun fitColumns(w: Int) {
            columns = if (sideways && w > 0) {
                val cell = if (wanted <= WIDE_ENTRY_COLUMNS) WIDE_CELL else CELL
                maxOf(FEWEST_COLUMNS, Math.round(w / dp(cell)))
            } else {
                wanted
            }
        }

        private fun recomputePageSize() {
            pageSize = maxOf(1, columns * rows)
            if (page * pageSize >= items.size) page = 0
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cellW = w / columns
            val cellH = if (sideways) minOf(dp(46f), h / rows) else dp(46f)
            val gridH = rows * cellH
            val top = maxOf(0f, (h - gridH - dp(6f)) / 2f)
            cells.clear()
            cellIndices.clear()
            val start = page * pageSize
            val end = minOf(items.size, start + pageSize)
            textPaint.typeface = regular
            for (i in start until end) {
                val local = i - start
                val row = local / columns
                val col = local % columns
                val cell = RectF(col * cellW, top + row * cellH, (col + 1) * cellW, top + (row + 1) * cellH)
                cells.add(cell)
                cellIndices.add(i)
                if (i == pressedIndex) {
                    paint.color = colorKey
                    canvas.drawRoundRect(
                        cell.left + dp(2f),
                        cell.top + dp(2f),
                        cell.right - dp(2f),
                        cell.bottom - dp(2f),
                        dp(10f),
                        dp(10f),
                        paint
                    )
                }
                val text = items[i]
                textPaint.color = colorText
                var size = 24f
                val len = text.codePointCount(0, text.length)
                if (len >= 5) {
                    size = 12f
                } else if (len >= 3) {
                    size = 15f
                } else if (len == 2) {
                    size = 19f
                }
                textPaint.textSize = sp(size)
                val fm = textPaint.fontMetrics
                val shown = if (sideways) textPaint.fit(text, cellW - dp(4f), sp(SMALLEST_NAME.toFloat())) else text
                canvas.drawText(shown, cell.centerX(), cell.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)
            }
            val pages = pageCount()
            if (pages > 1) {
                val barY = h - dp(2f)
                val trackH = maxOf(1f, dp(1.5f))
                linePaint.color = colorDivider
                canvas.drawRect(0f, barY, w, barY + trackH, linePaint)
                val seg = w / pages
                paint.color = colorText
                canvas.drawRect(page * seg, barY, (page + 1) * seg, barY + trackH, paint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val x = event.x
            val y = event.y
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = x
                    longPressFired = false
                    pressedIndex = -1
                    for (i in cells.indices) {
                        if (cells[i].contains(x, y)) {
                            pressedIndex = cellIndices[i]
                            mainHandler.postDelayed(longPressRunnable, 450)
                            break
                        }
                    }
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    val dx = x - downX
                    if (Math.abs(dx) > width * 0.15f) {
                        if (dx < 0 && page + 1 < pageCount()) {
                            page++
                        } else if (dx > 0 && page > 0) {
                            page--
                        }
                        pressedIndex = -1
                        invalidate()
                        return true
                    }
                    val idx = pressedIndex
                    pressedIndex = -1
                    invalidate()
                    if (longPressFired) return true
                    if (idx >= 0 && idx < items.size) {
                        listener?.onItemTap(idx, items[idx])
                    }
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    pressedIndex = -1
                    invalidate()
                    return true
                }
            }
            return super.onTouchEvent(event)
        }

        private fun dp(value: Float): Float = value * resources.displayMetrics.density

        @Suppress("DEPRECATION")
        private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity
    }
}
