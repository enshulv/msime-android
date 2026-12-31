/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Emoji / symbol picker adapted from fcitx5-android input/picker/
 * PickerLayout.kt, PickerTabsUi.kt, PickerPageUi.kt, PickerPaginationUi.kt.
 * Rewritten in Java as a self-contained panel with tabs, paged grid, swipe
 * paging and an embedded action row (ABC / delete).
 */
package app.msime.android.core

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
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
import app.msime.android.keyboard.FunctionFace
import app.msime.android.keyboard.InkCentred
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.PanelBottomRow
import app.msime.android.keyboard.fit
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.paintPanel
import kotlin.math.ceil

class PanelView(context: Context, private val sideways: Boolean = false) : LinearLayout(context) {
    interface Listener {
        fun onItemTap(index: Int, text: String)
        fun onItemLongPress(index: Int, text: String)
        fun onClose()
        fun onTabSelected(index: Int)
        fun onBackspace()
        fun onBackToKeyboard()
        fun onToggleLock() {}
        fun onSearch() {}
        fun onPunctuation(ascii: Char) {}
        fun onSpace() {}
        fun onEnter() {}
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
    private val bottomRow = KeyboardView(context)
    private var bottomRowStands = false
    val categories: View get() = tabScroll
    val actionKeys: View get() = actionBar
    private var listener: Listener? = null
    private var selectedTab = 0
    private var lock: Boolean? = null
    private var searches = false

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
        if (!sideways) {
            addView(tabScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(NAME_HEIGHT)))
        }

        pageView = PickerPageView(context)
        addView(pageView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        actionBar = LinearLayout(context)
        actionBar.orientation = if (sideways) VERTICAL else HORIZONTAL
        if (!sideways) {
            actionBar.setPadding(dp(6f), dp(2f), dp(6f), dp(4f))
            actionBar.gravity = Gravity.CENTER_VERTICAL
            addView(actionBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50f)))
            bottomRow.visibility = View.GONE
            bottomRow.setListener(BottomRowKeys())
            addView(bottomRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, WRAP))
        }
        buildActionBar()
    }

    private fun buildActionBar() {
        actionBar.removeAllViews()
        addActionButton("ABC", 1f) { listener?.onBackToKeyboard() }
        val gap = if (lock == null && !searches) KEY_GAP else KEY_GAP_BESIDE_LOCK
        lock?.let { locked ->
            if (!sideways) actionBar.addView(View(context), LinearLayout.LayoutParams(0, 0, gap))
            val button = addActionButton(context.getString(R.string.key_face_lock), 1f) { listener?.onToggleLock() }
            button.isSelected = locked
            if (locked) button.setTextColor(colorBg).also { button.background = actionFace(colorText) }
        }
        if (!sideways) actionBar.addView(View(context), LinearLayout.LayoutParams(0, 0, gap))
        if (searches) {
            addActionButton(context.getString(R.string.panel_search), 1f) { listener?.onSearch() }
            if (!sideways) actionBar.addView(View(context), LinearLayout.LayoutParams(0, 0, gap))
        }
        addActionButton(context.getString(R.string.panel_delete), 1f) { listener?.onBackspace() }
    }

    fun setKeys(locked: Boolean?, searchable: Boolean) {
        if (lock == locked && searches == searchable) return
        lock = locked
        searches = searchable
        buildActionBar()
        showBottom()
    }

    fun followKeys(source: KeyboardView?) {
        if (sideways) return
        val back = context.getString(R.string.key_face_back)
        bottomRowStands = source != null &&
            bottomRow.standInForBottomRow(source) { PanelBottomRow.from(it, back) }
        showBottom()
    }

    private fun showBottom() {
        if (sideways) return
        val locked = lock
        val asKeys = bottomRowStands && locked != null
        bottomRow.symbolsLocked = locked == true
        bottomRow.visibility = if (asKeys) View.VISIBLE else View.GONE
        actionBar.visibility = if (asKeys) View.GONE else View.VISIBLE
    }

    private fun actionFace(color: Int) = pill(color, dp(8f)).let {
        if (sideways) InsetDrawable(it, 0, dp(2f), 0, dp(2f)) else it
    }

    private fun addActionButton(label: String, weight: Float, action: () -> Unit): TextView {
        val tv = TextView(context)
        tv.text = label
        tv.setTextColor(colorKeyText)
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        tv.typeface = medium
        tv.gravity = Gravity.CENTER
        tv.background = actionFace(colorKey)
        tv.setOnClickListener { action() }
        val lp = if (sideways) {
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        } else {
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
        }
        lp.setMargins(dp(4f), 0, dp(4f), 0)
        actionBar.addView(tv, lp)
        return tv
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun refreshColors() {
        applyPalette(context)
        paintPanel(colorBg)
        buildActionBar()
        bottomRow.refreshColors()
        updateTabColors()
        pageView.refreshColors()
        invalidate()
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        colorBg = pal.keyboardColor
        colorText = pal.candidateText
        colorDivider = pal.divider
        val themed = ThemeManager.keyboardSkin(context) == null
        colorTabInactive = if (themed &&
            androidx.core.graphics.ColorUtils.calculateContrast(
                pal.candidateComment,
                pal.keyboardColor or android.graphics.Color.BLACK
            ) <
            4.5
        ) {
            pal.candidateText
        } else {
            pal.candidateComment
        }
        colorKey = if (themed) FunctionFace.of(pal.altKeyBackground, pal) else pal.altKeyBackground
        colorKeyText = if (themed) FunctionFace.ink(colorKey, pal) else pal.altKeyText
        selected = ThemeManager.selectedTab(context)
        regular = ThemeManager.keyboardTypeface(context, false)
        medium = ThemeManager.keyboardTypeface(context, true)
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
            val above = if (sideways) dp(8f) else dp(4f)
            tab.setPadding(side, above, side, above)
            tab.isSingleLine = true
            tab.minHeight = dp(if (sideways) 44f else NAME_HEIGHT)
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
            val chosen = i == selectedTab
            tab.setTextColor(marked?.second ?: if (chosen) colorKeyText else colorTabInactive)
            tab.typeface = if (chosen) medium else regular
            tab.background = when {
                marked != null -> pill(marked.first, dp(17f))
                chosen -> pill(colorKey, dp(17f))
                else -> null
            }
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun setContent(title: String, entries: List<String>?, notes: List<String>?, fromBottom: Boolean = false) {
        pageView.fromBottom = fromBottom
        pageView.setItems(entries, notes)
    }

    fun itemCount(): Int = pageView.itemCount()

    var page: Int
        get() = pageView.shownPage
        set(value) = pageView.turnTo(value)

    private inner class BottomRowKeys : KeyboardView.Listener {
        override fun onKey(key: KeyboardLayouts.Key, action: Int) {
            if (action != KeyboardLayouts.ACTION_TAP && action != KeyboardLayouts.ACTION_LONG_PRESS) return
            val listener = listener ?: return
            when (val pressed = key.action) {
                KeyAction.ModeLetters -> listener.onBackToKeyboard()
                KeyAction.SymbolLock -> listener.onToggleLock()
                KeyAction.PanelSearch -> listener.onSearch()
                KeyAction.Delete -> listener.onBackspace()
                KeyAction.Space -> listener.onSpace()
                KeyAction.Enter -> listener.onEnter()
                is KeyAction.Punctuation -> listener.onPunctuation(pressed.ascii)
                else -> Unit
            }
        }

        override fun onHeightChanged() {}
    }

    private fun dp(value: Float): Int = Math.round(value * resources.displayMetrics.density)

    private fun pill(color: Int, radius: Int): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = radius.toFloat()
        return d
    }

    private companion object {
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val LEAST_CELL = 42f
        const val MOST_UPRIGHT_COLUMNS = 8
        const val WANTED_ROWS = 4
        const val ROW = 46f
        const val LEAST_ROW = 34f
        const val PAGE_BAR = 6f
        const val GLYPH = 24f
        const val GLYPH_SHARE = 0.7f
        const val GLYPH_GAP = 4f
        const val PAIR_LEAST_SHARE = 0.75f
        const val TEXT = 15f
        const val TEXT_SHARE = 0.5f
        const val TEXT_GAP = 16f
        const val NAME_HEIGHT = 40f
        const val KEY_GAP = 3f
        const val KEY_GAP_BESIDE_LOCK = 1f
        const val NAME = 14
        const val SMALLEST_NAME = 9
    }

    private class Placed(
        val index: Int,
        val page: Int,
        val row: Int,
        val column: Int,
        val span: Int,
        val size: Float,
        val shown: String
    )

    private inner class PickerPageView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val items = ArrayList<String>()
        private val notes = ArrayList<String>()
        private val cells = ArrayList<RectF>()
        private val cellIndices = ArrayList<Int>()
        private var placed: List<Placed>? = null
        var fromBottom = false
        private var columns = MOST_UPRIGHT_COLUMNS
        private var rows = WANTED_ROWS
        private var page = 0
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
            placed = null
            invalidate()
        }

        fun setItems(entries: List<String>?, annotations: List<String>?) {
            items.clear()
            notes.clear()
            if (entries != null) items.addAll(entries)
            if (annotations != null) notes.addAll(annotations)
            page = 0
            placed = null
            invalidate()
        }

        fun itemCount(): Int = items.size

        val shownPage: Int get() = page

        fun turnTo(wanted: Int) {
            page = wanted.coerceIn(0, pageCount() - 1)
            invalidate()
        }

        fun pageCount(): Int = (arranged().lastOrNull()?.page ?: 0) + 1

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            placed = null
        }

        private fun arranged(): List<Placed> = placed ?: arrange().also {
            placed = it
            if (page > (it.lastOrNull()?.page ?: 0)) page = 0
        }

        private fun arrange(): List<Placed> {
            measureGrid()
            textPaint.typeface = regular
            val result = ArrayList<Placed>(items.size)
            var sheet = 0
            var row = 0
            var column = 0
            for ((index, text) in items.withIndex()) {
                val (span, size, shown) = if (width == 0) Triple(1, sp(GLYPH), text) else sized(text)
                if (column + span > columns) {
                    column = 0
                    row++
                }
                if (row >= rows) {
                    row = 0
                    sheet++
                }
                result.add(Placed(index, sheet, if (fromBottom) rows - 1 - row else row, column, span, size, shown))
                column += span
            }
            return result
        }

        private fun measureGrid() {
            if (width == 0 || height == 0) {
                columns = MOST_UPRIGHT_COLUMNS
                rows = WANTED_ROWS
                return
            }
            val fitting = (width / dp(LEAST_CELL)).toInt()
            columns = maxOf(1, if (sideways) fitting else minOf(MOST_UPRIGHT_COLUMNS, fitting))
            val room = height - dp(PAGE_BAR)
            val fitted = if (sideways) {
                (room / dp(LEAST_CELL)).toInt()
            } else {
                maxOf((room / dp(ROW)).toInt(), minOf(WANTED_ROWS, (room / dp(LEAST_ROW)).toInt()))
            }
            rows = maxOf(1, fitted)
        }

        private fun rowHeight(): Float = minOf(dp(ROW), (height - dp(PAGE_BAR)) / rows)

        private fun sized(text: String): Triple<Int, Float, String> {
            val cell = width.toFloat() / columns
            val glyph = minOf(sp(GLYPH), rowHeight() * GLYPH_SHARE)
            textPaint.textSize = glyph
            val wide = textPaint.measureText(text)
            val room = cell - dp(GLYPH_GAP)
            if (wide <= room) return Triple(1, glyph, text)
            if (InkCentred.applies(text) && wide * PAIR_LEAST_SHARE <= room) {
                return Triple(1, glyph * room / wide, text)
            }
            textPaint.textSize = minOf(sp(TEXT), rowHeight() * TEXT_SHARE)
            val span = ceil((textPaint.measureText(text) + dp(TEXT_GAP)) / cell).toInt().coerceIn(1, columns)
            val shown = textPaint.fit(text, span * cell - dp(TEXT_GAP) / 2, sp(SMALLEST_NAME.toFloat()))
            return Triple(span, textPaint.textSize, shown)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val all = arranged()
            val cellW = w / columns
            val cellH = rowHeight()
            val spare = h - rows * cellH - dp(PAGE_BAR)
            val top = maxOf(0f, if (fromBottom) spare else spare / 2f)
            cells.clear()
            cellIndices.clear()
            textPaint.typeface = regular
            textPaint.color = colorText
            for (item in all) {
                if (item.page != page) continue
                val left = item.column * cellW
                val upper = top + item.row * cellH
                val cell = RectF(left, upper, left + item.span * cellW, upper + cellH)
                cells.add(cell)
                cellIndices.add(item.index)
                if (item.index == pressedIndex) {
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
                textPaint.textSize = item.size
                val fm = textPaint.fontMetrics
                val at = if (InkCentred.applies(item.shown)) {
                    InkCentred.place(textPaint, item.shown, cell.centerX(), cell.centerY())
                } else {
                    PointF(cell.centerX(), cell.centerY() - (fm.ascent + fm.descent) / 2f)
                }
                canvas.drawText(item.shown, at.x, at.y, textPaint)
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
