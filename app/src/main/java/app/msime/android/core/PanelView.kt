/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Emoji / symbol picker adapted from fcitx5-android input/picker/
 * PickerLayout.kt, PickerTabsUi.kt, PickerPageUi.kt, PickerPaginationUi.kt.
 * Rewritten in Java as a self-contained panel with tabs, a grid that
 * scrolls down and an embedded action row (ABC / delete).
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
    private var colorTabInactive = 0
    private var colorKey = 0
    private var colorKeyText = 0
    private var selected: Pair<Int, Int>? = null
    private var regular: Typeface = Typeface.DEFAULT
    private var medium: Typeface = Typeface.DEFAULT_BOLD

    private val tabScroll: FrameLayout
    private val tabBar: LinearLayout
    private val tabViews = ArrayList<TextView>()
    private val grid = PickerGridView(context)
    private val scroll = ScrollView(context)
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

        scroll.addView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, WRAP))
        addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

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
        addActionButton("ABC") { listener?.onBackToKeyboard() }
        if (sideways) {
            lock?.let { addLock(actionBar, it, 1f) }
            if (searches) addSearch(actionBar, 1f)
        } else {
            actionBar.addView(betweenRow(), LinearLayout.LayoutParams(0, FILL, BETWEEN_SHARE))
        }
        addActionButton(context.getString(R.string.panel_delete)) { listener?.onBackspace() }
    }

    private fun betweenRow() = LinearLayout(context).also { row ->
        val locked = lock
        val keys = listOf(locked != null, searches).count { it }
        val share = if (keys > 1) SHARE_OF_TWO else 1f
        val gap = (BETWEEN_SHARE - keys * share) / (keys + 1)
        addGap(row, gap)
        if (locked != null) {
            addLock(row, locked, share)
            addGap(row, gap)
        }
        if (searches) {
            addSearch(row, share)
            addGap(row, gap)
        }
    }

    private fun addGap(row: LinearLayout, share: Float) =
        row.addView(View(context), LinearLayout.LayoutParams(0, 0, share))

    private fun addLock(row: LinearLayout, locked: Boolean, share: Float) {
        val button = addActionButton(context.getString(R.string.key_face_lock), row, share) { listener?.onToggleLock() }
        button.isSelected = locked
        if (locked) button.setTextColor(colorBg).also { button.background = actionFace(colorText) }
    }

    private fun addSearch(row: LinearLayout, share: Float) {
        addActionButton(context.getString(R.string.panel_search), row, share) { listener?.onSearch() }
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

    private fun addActionButton(
        label: String,
        row: LinearLayout = actionBar,
        share: Float = 1f,
        action: () -> Unit
    ): TextView {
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
            LinearLayout.LayoutParams(0, FILL, share)
        }
        lp.setMargins(dp(4f), 0, dp(4f), 0)
        row.addView(tv, lp)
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
        grid.refreshColors()
        invalidate()
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        colorBg = pal.keyboardColor
        colorText = pal.candidateText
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
    fun setContent(title: String, entries: List<String>?, notes: List<String>?) {
        grid.setItems(entries.orEmpty())
        scrolled = 0
    }

    fun itemCount(): Int = grid.itemCount()

    var scrolled: Int
        get() = scroll.scrollY
        set(value) {
            scroll.scrollTo(0, value)
            scroll.fling(0)
        }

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
        const val FILL = ViewGroup.LayoutParams.MATCH_PARENT
        const val LEAST_CELL = 42f
        const val MOST_UPRIGHT_COLUMNS = 8
        const val ROW = 44f
        const val GLYPH = 24f
        const val GLYPH_SHARE = 0.7f
        const val GLYPH_GAP = 4f
        const val PAIR_LEAST_SHARE = 0.75f
        const val TEXT = 15f
        const val TEXT_SHARE = 0.5f
        const val TEXT_GAP = 16f
        const val NAME_HEIGHT = 40f
        const val BETWEEN_SHARE = 3f
        const val SHARE_OF_TWO = 0.8f
        const val NAME = 14
        const val SMALLEST_NAME = 9
        const val LONG_PRESS_MS = 450L
    }

    private class Placed(val index: Int, val cell: RectF, val size: Float, val shown: String, val at: PointF)

    private inner class PickerGridView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private var items = emptyList<String>()
        private var placed = emptyList<Placed>()
        private var placedAcross = 0
        private var columns = MOST_UPRIGHT_COLUMNS
        private var pressed: Placed? = null
        private var longPressFired = false
        private val mainHandler = Handler(Looper.getMainLooper())
        private val longPressRunnable = Runnable {
            val held = pressed ?: return@Runnable
            val listener = listener ?: return@Runnable
            longPressFired = true
            listener.onItemLongPress(held.index, items[held.index])
        }

        fun refreshColors() = rearrange()

        fun setItems(entries: List<String>) {
            release()
            items = entries.toList()
            rearrange()
        }

        fun itemCount(): Int = items.size

        private fun rearrange() {
            placed = emptyList()
            placedAcross = 0
            requestLayout()
            invalidate()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val across = MeasureSpec.getSize(widthMeasureSpec)
            if (across != placedAcross) {
                placed = arrange(across)
                placedAcross = across
            }
            setMeasuredDimension(across, ceil(placed.lastOrNull()?.cell?.bottom ?: 0f).toInt())
        }

        private fun arrange(across: Int): List<Placed> {
            if (across == 0) return emptyList()
            val fitting = (across / dp(LEAST_CELL)).toInt()
            columns = maxOf(1, if (sideways) fitting else minOf(MOST_UPRIGHT_COLUMNS, fitting))
            val wide = across.toFloat() / columns
            textPaint.typeface = regular
            var row = 0
            var column = 0
            return items.mapIndexed { index, text ->
                val (span, size, shown) = sized(text, wide)
                if (column + span > columns) {
                    column = 0
                    row++
                }
                val cell = RectF(column * wide, row * dp(ROW), (column + span) * wide, (row + 1) * dp(ROW))
                column += span
                textPaint.textSize = size
                Placed(index, cell, size, shown, centred(shown, cell))
            }
        }

        private fun centred(shown: String, cell: RectF): PointF {
            if (InkCentred.applies(shown)) {
                return InkCentred.place(textPaint, shown, cell.centerX(), cell.centerY())
            }
            val metrics = textPaint.fontMetrics
            return PointF(cell.centerX(), cell.centerY() - (metrics.ascent + metrics.descent) / 2f)
        }

        private fun sized(text: String, cell: Float): Triple<Int, Float, String> {
            val glyph = minOf(sp(GLYPH), dp(ROW) * GLYPH_SHARE)
            textPaint.textSize = glyph
            val wide = textPaint.measureText(text)
            val room = cell - dp(GLYPH_GAP)
            if (wide <= room) return Triple(1, glyph, text)
            if (InkCentred.applies(text) && wide * PAIR_LEAST_SHARE <= room) {
                return Triple(1, glyph * room / wide, text)
            }
            textPaint.textSize = minOf(sp(TEXT), dp(ROW) * TEXT_SHARE)
            val span = ceil((textPaint.measureText(text) + dp(TEXT_GAP)) / cell).toInt().coerceIn(1, columns)
            val shown = textPaint.fit(text, span * cell - dp(TEXT_GAP) / 2, sp(SMALLEST_NAME.toFloat()))
            return Triple(span, textPaint.textSize, shown)
        }

        override fun onDraw(canvas: Canvas) {
            pressed?.let {
                paint.color = colorKey
                val inset = dp(2f)
                val face = RectF(it.cell).apply { inset(inset, inset) }
                canvas.drawRoundRect(face, dp(10f), dp(10f), paint)
            }
            textPaint.typeface = regular
            textPaint.color = colorText
            for (item in placed) {
                textPaint.textSize = item.size
                canvas.drawText(item.shown, item.at.x, item.at.y, textPaint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressFired = false
                    pressed = placed.find { it.cell.contains(event.x, event.y) }
                    if (pressed != null) mainHandler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                    invalidate()
                }

                MotionEvent.ACTION_MOVE -> if (pressed?.cell?.contains(event.x, event.y) == false) release()

                MotionEvent.ACTION_UP -> {
                    val tapped = pressed
                    release()
                    if (tapped != null && !longPressFired) listener?.onItemTap(tapped.index, items[tapped.index])
                }

                MotionEvent.ACTION_CANCEL -> release()

                else -> return super.onTouchEvent(event)
            }
            return true
        }

        private fun release() {
            mainHandler.removeCallbacks(longPressRunnable)
            pressed = null
            invalidate()
        }

        private fun dp(value: Float): Float = value * resources.displayMetrics.density

        @Suppress("DEPRECATION")
        private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity
    }
}
