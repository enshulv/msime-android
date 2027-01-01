/*
 * SPDX-License-Identifier: LGPL-2.1-or-later AND GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Expanded candidate grid (paging + tabs/actions) adapted from
 * fcitx5-android input/candidates/expanded/ExpandedCandidateLayout.kt and
 * GridPagingCandidateViewAdapter.kt.
 */
package app.msime.android.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeProvider
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.input.InputFeedbacks
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager
import kotlin.math.ceil
import kotlin.math.hypot

class ExpandedCandidateView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    View(context, attrs) {

    interface Listener {
        fun onCandidateSelected(indexInAll: Int)
        fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float)
        fun onBackspace()
        fun onClose()
    }

    private var colorBg = 0
    private var colorText = 0
    private var colorComment = 0
    private var colorDivider = 0
    private var colorIcon = 0
    private var colorHighlight = 0
    private var colorBar = 0
    private var colorChosen = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var corner = 0f
    private var regular: Typeface = Typeface.DEFAULT
    private var medium: Typeface = Typeface.DEFAULT_BOLD
    private var iconPrev: Drawable? = null
    private var iconNext: Drawable? = null
    private var iconDelete: Drawable? = null
    private var iconCollapse: Drawable? = null

    private var candidates: List<MsimeEngine.Candidate> = ArrayList()
    private var columns = 4
    private var page = 0
        set(value) {
            if (field == value) return
            field = value
            spoken.changed()
            onPageChanged()
        }
    var comment: (MsimeEngine.Candidate) -> String = { it.annotation }
    var onPageChanged: () -> Unit = {}
    private var pageSize = 20
    private var shownColumns = 4
    private var shownRows = ROWS
    var highlighted = -1
        private set
    val pages: CandidatePages
        get() = pagesNumberedFrom(0)

    fun pagesNumberedFrom(unnumbered: Int) = CandidatePages(candidates.size, unnumbered) { start, _ -> fitting(start) }

    private val fitted = HashMap<Int, Int>()

    private fun fitting(start: Int): Int {
        if (width == 0 || height == 0) return pageSize
        return fitted.getOrPut(start) { tilesFrom(start, gridArea()).size }
    }
    val pageLength: Int
        get() = pageSize
    val currentPage: Int
        get() = page
    private var listener: Listener? = null

    var singleCharacters: Boolean? = null
        set(value) {
            if (field == value) return
            val scrolled = field == true
            field = value
            if (scrolled || value == true) {
                page = 0
                scroll.jumpTo(0f)
            }
            spoken.changed()
            invalidate()
        }
    var onSingleCharacters: (Boolean) -> Unit = {}
    var style = CandidateStyle()
        set(value) {
            field = value
            fitted.clear()
            invalidate()
        }

    private val scrolling: Boolean
        get() = singleCharacters == true
    private val scroll = CandidateScroll(this, { furthestScroll() }, {}, vertical = true)

    private val spoken = SpokenNodes(this, ::spokenCells)
    var secretField = false
        set(value) {
            field = value
            spoken.changed()
        }
    private val prevRect = RectF()
    private val nextRect = RectF()
    private val deleteRect = RectF()
    private val closeRect = RectF()
    private val allRect = RectF()
    private val singleRect = RectF()
    private val cells = ArrayList<RectF>()
    private val cellIndices = ArrayList<Int>()

    private var held: PressedCandidate? = null
    private val pressedIndex: Int
        get() = held?.indexIn(candidates.size) { candidates[it].text } ?: -1
    private var pressedButton = BUTTON_NONE
    private var downX = 0f
    private var downY = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var longPressFired = false
    private var touchingGrid = false
    private var stoppedCoasting = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        val listener = listener
        val index = pressedIndex
        if (index >= 0 && listener != null) {
            longPressFired = true
            listener.onCandidateLongPress(index, candidates[index].text, downRawX, downRawY)
        }
    }

    private var chosenLook: ChosenLook? = null

    init {
        applyPalette(context)
        linePaint.color = colorDivider
        headerPaint.color = colorBar
        textPaint.textAlign = Paint.Align.CENTER
        subPaint.textAlign = Paint.Align.CENTER
        loadFonts(context)
        iconPrev = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_left)
        iconNext = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_right)
        iconDelete = ContextCompat.getDrawable(context, R.drawable.ic_key_backspace)
        iconCollapse = ContextCompat.getDrawable(context, R.drawable.ic_material_expand_more)
    }

    private fun loadFonts(context: Context) {
        regular = Fonts.regular(context)
        medium = Fonts.medium(context)
        textPaint.typeface = regular
        subPaint.typeface = regular
    }

    fun refreshColors() {
        applyPalette(context)
        linePaint.color = colorDivider
        headerPaint.color = colorBar
        loadFonts(context)
        fitted.clear()
        invalidate()
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        corner = dp(ThemeManager.keyRadiusDp(context).toFloat())
        colorBg = pal.keyboardColor
        colorBar = pal.barColor
        colorText = pal.candidateText
        colorComment = pal.candidateComment
        colorDivider = pal.divider
        colorIcon = pal.candidateText
        colorHighlight = pal.keyPressHighlight
        colorChosen = chosenInk(pal)
        chosenLook = ChosenLook.of(context)
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setColumns(columns: Int) {
        this.columns = maxOf(3, minOf(6, columns))
        updatePageSize()
    }

    private val sideways: Boolean
        get() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun updatePageSize() {
        if (sideways && width > 0) {
            val uprightCell = dp(UPRIGHT_WIDTH) / columns
            val gridWidth = width - dp(PAGING_COLUMN) - dp(KEY_COLUMN)
            shownColumns = maxOf(columns, Math.round(gridWidth / uprightCell))
            shownRows = maxOf(1, (height / dp(TAPPABLE)).toInt())
        } else {
            shownColumns = columns
            shownRows = ROWS
        }
        pageSize = shownColumns * shownRows
        fitted.clear()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updatePageSize()
        if (pages.start(page) == null) page = 0
        scrollToPage()
    }

    fun setCandidates(list: List<MsimeEngine.Candidate>?) {
        if (list?.map { it.text } != candidates.map { it.text }) {
            highlighted = -1
            page = 0
            scroll.jumpTo(0f)
        }
        candidates = list ?: ArrayList()
        fitted.clear()
        if (pages.start(page) == null) page = 0
        spoken.changed()
        invalidate()
    }

    fun highlight(index: Int) {
        highlighted = index
        page = pages.pageOf(index)
        scrollToPage()
        invalidate()
    }

    private fun turnTo(target: Int) {
        page = target
        scrollToPage()
        invalidate()
    }

    private fun rowHeight(): Float = gridArea().height() / shownRows

    private fun furthestScroll(): Float {
        val rows = (candidates.size + shownColumns - 1) / shownColumns
        return maxOf(0f, rows * rowHeight() - gridArea().height())
    }

    private fun scrollToPage() {
        if (!scrolling || height == 0) return
        scroll.jumpTo(minOf(page * shownRows * rowHeight(), furthestScroll()))
    }

    private fun pageFromScroll() {
        val furthest = furthestScroll()
        page = if (furthest > 0f && scroll.offset >= furthest - 1f) {
            pageCount - 1
        } else {
            ((scroll.offset + 1f) / (shownRows * rowHeight())).toInt().coerceIn(0, pageCount - 1)
        }
    }

    override fun computeScroll() {
        if (!scrolling || height == 0) return
        scroll.advance()
        pageFromScroll()
    }

    private val wheel = WheelPaging()

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!style.swipePaging || candidates.isEmpty() || !event.isWheelScroll) return super.onGenericMotionEvent(event)
        val pagesToTurn = wheel.pagesFor(event)
        val target = page + pagesToTurn
        if (pagesToTurn != 0 && target in 0 until pageCount) turnTo(target)
        return true
    }

    fun resetPage() {
        page = 0
        highlighted = -1
        scroll.jumpTo(0f)
        invalidate()
    }

    val pageCount: Int
        get() = maxOf(1, pages.count)

    fun visibleCandidates(): List<MsimeEngine.Candidate> =
        pages.let { candidates.subList(it.startOf(page), it.end(page)) }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val asked = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
        val height = if (asked) MeasureSpec.getSize(heightMeasureSpec) else Math.round(dp(264f))
        setMeasuredDimension(width, height)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint(canvas)
        spoken.drawn()
    }

    private fun paint(canvas: Canvas) {
        canvas.drawColor(colorBg)
        val grid = if (sideways) drawSideColumns(canvas) else drawHeader(canvas)
        cells.clear()
        cellIndices.clear()
        if (candidates.isEmpty()) {
            textPaint.typeface = regular
            textPaint.textSize = sp(14f)
            textPaint.color = colorComment
            canvas.drawText(
                context.getString(R.string.candidates_none),
                grid.centerX(),
                if (sideways) grid.centerY() else dp(42f) + (grid.bottom - dp(42f)) / 2f,
                textPaint
            )
            return
        }
        if (scrolling) drawScrolled(canvas, grid) else drawPage(canvas, grid)
    }

    private fun drawPage(canvas: Canvas, grid: RectF) {
        for (tile in tilesFrom(pages.startOf(page), grid)) drawTile(canvas, tile, grid)
    }

    private fun drawScrolled(canvas: Canvas, grid: RectF) {
        val rowHeight = grid.height() / shownRows
        val above = (scroll.offset / rowHeight).toInt().coerceAtLeast(0)
        val shifted = RectF(grid)
        shifted.offset(0f, above * rowHeight - scroll.offset)
        canvas.save()
        canvas.clipRect(grid)
        for (tile in tilesFrom(above * shownColumns, shifted, shownRows + 1)) drawTile(canvas, tile, shifted)
        canvas.restore()
        cells.forEach { it.top = it.top.coerceIn(grid.top, grid.bottom) }
        cells.forEach { it.bottom = it.bottom.coerceIn(grid.top, grid.bottom) }
    }

    private fun gridArea(): RectF = if (sideways) {
        RectF(dp(PAGING_COLUMN), 0f, width - dp(KEY_COLUMN), height.toFloat())
    } else {
        RectF(0f, dp(HEADER) + maxOf(1f, dp(1f)), width.toFloat(), height.toFloat())
    }

    private fun tilesFrom(start: Int, grid: RectF, rows: Int = shownRows): List<Tile> {
        val cellW = grid.width() / shownColumns
        val cellH = grid.height() / shownRows
        return flowTiles(start, candidates.size, shownColumns, rows) { sizeOf(it, cellW, cellH) }
    }

    private fun prepareText(index: Int, cellH: Float) {
        textPaint.typeface = if (index == 0) medium else regular
        textPaint.textSize = minOf(sp(style.scaledSp(TEXT_SP)), cellH * MAX_TEXT_CELL_SHARE)
        subPaint.typeface = regular
        subPaint.textSize = resources.smallTextSize(9f)
        textPaint.textSize = textPaint.sizeAboveReading(
            deepestReference(candidates[index].label),
            regular,
            cellH / 2f - dp(6f),
            subPaint,
            cellH - dp(5f),
            dp(1f),
            dp(TEXT_SP)
        )
    }

    private fun lineHeight(): Float = textPaint.fontMetrics.let { it.descent - it.ascent }

    private fun noteRoom(index: Int): Float = if (comment(candidates[index]).isNotEmpty()) dp(NOTE_ROOM) else 0f

    private fun sizeOf(index: Int, cellW: Float, cellH: Float): TileSize {
        prepareText(index, cellH)
        val label = candidates[index].label
        val wanted = textPaint.measureText(label) + dp(CELL_PADDING)
        if (wanted <= cellW * shownColumns) {
            return TileSize(ceil(wanted / cellW).toInt().coerceIn(1, shownColumns), 1)
        }
        val tall = lines(label, cellW * shownColumns - dp(CELL_PADDING)).size * lineHeight() + noteRoom(index)
        return TileSize(shownColumns, ceil(tall / cellH).toInt().coerceIn(1, shownRows))
    }

    private fun lines(text: String, width: Float): List<String> {
        val lines = ArrayList<String>()
        var from = 0
        while (from < text.length) {
            var count = maxOf(1, textPaint.breakText(text, from, text.length, true, width, null))
            if (Character.isHighSurrogate(text[from + count - 1])) count += if (count > 1) -1 else 1
            lines.add(text.substring(from, from + count))
            from += count
        }
        return lines
    }

    private fun shownLines(index: Int, width: Float, height: Float): List<String> {
        val label = candidates[index].label
        if (textPaint.measureText(label) <= width) return listOf(label)
        val all = lines(label, width)
        val room = maxOf(1, ((height - noteRoom(index)) / lineHeight()).toInt())
        if (all.size <= room) return all
        val kept = all.takeLast(room)
        return listOf(textPaint.keepingTail(label.dropLast(kept.drop(1).sumOf { it.length }), width)) + kept.drop(1)
    }

    private fun drawTile(canvas: Canvas, tile: Tile, grid: RectF) {
        val i = tile.index
        val cellW = grid.width() / shownColumns
        val cellH = grid.height() / shownRows
        val left = grid.left + tile.column * cellW
        val top = grid.top + tile.row * cellH
        val cell = RectF(
            left,
            top,
            grid.left + (tile.column + tile.size.columns) * cellW,
            grid.top + (tile.row + tile.size.rows) * cellH
        )
        cells.add(cell)
        cellIndices.add(i)
        val candidate = candidates[i]
        val chosen = i == pages.selected(highlighted)
        val look = chosenLook
        if (look != null) {
            val box = RectF(cell)
            box.inset(dp(2f), dp(2f))
            look.paint(canvas, box, chosen, i == pressedIndex, dp(8f), dp(6f))
        } else if (i == pressedIndex || i == highlighted || (chosen && style.firstBackground)) {
            paint.color = ColorUtils.compositeColors(colorHighlight, colorBg)
            canvas.drawRect(cell, paint)
        }
        if (look == null && tile.column + tile.size.columns < shownColumns) {
            val half = dp(SEPARATOR_HALF_DP)
            canvas.drawRect(cell.right - dp(1f), cell.centerY() - half, cell.right, cell.centerY() + half, linePaint)
        }
        val note = comment(candidate)
        prepareText(i, cellH)
        val theme = if (chosen) look?.text ?: colorChosen else colorText
        textPaint.color = style.textColor(chosen, theme)
        if (look != null && chosen) textPaint.typeface = medium
        val room = cell.width() - dp(CELL_PADDING)
        val lines = shownLines(i, room, cell.height())
        val tfm = textPaint.fontMetrics
        var cy = cell.centerY() - (tfm.ascent + tfm.descent) / 2f - (lines.size - 1) * lineHeight() / 2f
        if (note.isNotEmpty()) cy -= dp(6f)
        for (line in lines) {
            canvas.drawText(line, cell.centerX(), cy, textPaint)
            cy += lineHeight()
        }
        if (note.isNotEmpty()) {
            subPaint.typeface = regular
            subPaint.textSize = resources.smallTextSize(9f)
            subPaint.color = colorComment
            val shownNote = subPaint.fit(note, room, subPaint.textSize)
            canvas.drawText(shownNote, cell.centerX(), cell.bottom - dp(5f), subPaint)
        }
    }

    private fun drawHeader(canvas: Canvas): RectF {
        val w = width.toFloat()
        val headerH = dp(HEADER)
        canvas.drawRect(0f, 0f, w, headerH, headerPaint)
        canvas.drawRect(0f, headerH, w, headerH + maxOf(1f, dp(1f)), linePaint)

        val btn = dp(42f)
        prevRect.set(dp(4f), 0f, dp(4f) + btn, headerH)
        nextRect.set(dp(4f) + btn * 2, 0f, dp(4f) + btn * 3, headerH)
        deleteRect.set(w - btn * 2 - dp(4f), 0f, w - btn - dp(4f), headerH)
        closeRect.set(w - btn - dp(4f), 0f, w - dp(4f), headerH)
        hidePagingWithoutPages()
        drawButtons(canvas)
        val right = deleteRect.left - dp(4f)
        val segment = minOf(dp(SEGMENT), (right - dp(4f) - btn * 3) / 2f)
        singleRect.set(right - segment, 0f, right, headerH)
        allRect.set(right - segment * 2, 0f, right - segment, headerH)
        drawSwitch(canvas, vertical = false)
        drawPageNumber(canvas, dp(4f) + btn * 1.5f, headerH / 2f)
        return gridArea()
    }

    private fun drawSideColumns(canvas: Canvas): RectF {
        val w = width.toFloat()
        val h = height.toFloat()
        val left = dp(PAGING_COLUMN)
        val right = w - dp(KEY_COLUMN)
        val line = maxOf(1f, dp(1f))
        canvas.drawRect(0f, 0f, left, h, headerPaint)
        canvas.drawRect(right, 0f, w, h, headerPaint)
        canvas.drawRect(left - line, 0f, left, h, linePaint)
        canvas.drawRect(right, 0f, right + line, h, linePaint)

        val quarter = h / 4f
        closeRect.set(right, 0f, w, quarter)
        deleteRect.set(right, quarter, w, quarter * 2)
        prevRect.set(right, quarter * 2, w, quarter * 3)
        nextRect.set(right, quarter * 3, w, h)
        hidePagingWithoutPages()
        drawButtons(canvas)
        val segment = maxOf(dp(TAPPABLE), h / 3f)
        allRect.set(0f, 0f, left - line, segment)
        singleRect.set(0f, segment, left - line, segment * 2)
        drawSwitch(canvas, vertical = true)
        drawPageNumber(canvas, left / 2f, if (singleCharacters == null) h / 2f else (segment * 2 + h) / 2f)
        return gridArea()
    }

    private fun hidePagingWithoutPages() {
        if (pageCount > 1) return
        prevRect.setEmpty()
        nextRect.setEmpty()
    }

    private fun drawButtons(canvas: Canvas) {
        val dimmedIcon = (colorIcon and 0x00FFFFFF) or 0x55000000
        drawIcon(canvas, iconPrev, prevRect, if (page > 0) colorIcon else dimmedIcon)
        drawIcon(canvas, iconNext, nextRect, if (page + 1 < pageCount) colorIcon else dimmedIcon)
        drawIcon(canvas, iconDelete, deleteRect, colorIcon)
        drawIcon(canvas, iconCollapse, closeRect, colorIcon)
    }

    private fun drawPageNumber(canvas: Canvas, x: Float, middle: Float) {
        if (pageCount == 1) return
        textPaint.color = colorText
        textPaint.typeface = medium
        textPaint.textSize = resources.smallTextSize(13f)
        val fm = textPaint.fontMetrics
        canvas.drawText("${page + 1} / $pageCount", x, middle - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawSwitch(canvas: Canvas, vertical: Boolean) {
        val single = singleCharacters
        if (single == null) {
            allRect.setEmpty()
            singleRect.setEmpty()
            return
        }
        val track = RectF(allRect)
        track.union(singleRect)
        track.inset(dp(if (vertical) 6f else 0f), dp(if (vertical) 3f else 7f))
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = maxOf(1f, dp(1f))
        paint.color = colorDivider
        canvas.drawRoundRect(track, corner, corner, paint)
        paint.style = Paint.Style.FILL
        val chosen = RectF(if (single) singleRect else allRect)
        chosen.intersect(track)
        chosen.inset(dp(2f), dp(2f))
        paint.color = ColorUtils.compositeColors(colorHighlight, colorBar)
        canvas.drawRoundRect(chosen, corner, corner, paint)
        drawSegment(canvas, allRect, R.string.candidates_all, !single)
        drawSegment(canvas, singleRect, R.string.candidates_single, single)
    }

    private fun drawSegment(canvas: Canvas, area: RectF, name: Int, chosen: Boolean) {
        textPaint.color = if (chosen) colorText else colorComment
        textPaint.typeface = if (chosen) medium else regular
        textPaint.textSize = sp(14f)
        val label = textPaint.fit(context.getString(name), area.width() - dp(CELL_PADDING), sp(10f))
        val fm = textPaint.fontMetrics
        canvas.drawText(label, area.centerX(), area.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawIcon(canvas: Canvas, drawable: Drawable?, area: RectF, color: Int) {
        if (drawable == null || area.isEmpty) return
        val half = dp(11f)
        drawable.setTint(color)
        drawable.setBounds(
            Math.round(area.centerX() - half),
            Math.round(area.centerY() - half),
            Math.round(area.centerX() + half),
            Math.round(area.centerY() + half)
        )
        drawable.draw(canvas)
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = spoken

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        spoken.hover(event) || super.dispatchHoverEvent(event)

    private fun spokenCells(): List<SpokenNode> {
        val hidden = withheldFromSpeech(context, secretField)
        val words = cells.zip(cellIndices).mapNotNull { (cell, index) ->
            val candidate = candidates.getOrNull(index)?.takeUnless { cell.isEmpty } ?: return@mapNotNull null
            val note = comment(candidate)
            val said = listOf(candidate.label, note).filter { it.isNotEmpty() }.joinToString("，")
            SpokenNode(
                bounds = cell,
                name = if (hidden) context.getString(R.string.key_spoken_hidden) else said,
                click = { listener?.onCandidateSelected(index) },
                longClick = if (hidden) null else ({ pressLong(index, cell) }),
                selected = index == highlighted,
                content = listOf(candidate.text, said)
            )
        }
        val buttons = listOfNotNull(
            button(prevRect, page > 0, R.string.candidates_spoken_previous) { turnTo(page - 1) },
            button(nextRect, page + 1 < pageCount, R.string.candidates_spoken_next) { turnTo(page + 1) },
            button(allRect, true, R.string.candidates_all, singleCharacters == false) { choose(false) },
            button(singleRect, true, R.string.candidates_single, singleCharacters == true) { choose(true) },
            button(deleteRect, true, R.string.key_spoken_delete) { listener?.onBackspace() },
            button(closeRect, true, R.string.candidates_spoken_collapse) { listener?.onClose() }
        )
        return buttons + words
    }

    private fun button(
        area: RectF,
        shown: Boolean,
        name: Int,
        selected: Boolean = false,
        press: () -> Unit
    ): SpokenNode? = SpokenNode(area, context.getString(name), press, selected = selected)
        .takeIf { shown && !area.isEmpty }

    private fun choose(single: Boolean) {
        if (singleCharacters != single) onSingleCharacters(single)
    }

    private fun pressLong(index: Int, cell: RectF) {
        val origin = IntArray(2).also(::getLocationOnScreen)
        val word = candidates.getOrNull(index) ?: return
        listener?.onCandidateLongPress(index, word.text, origin[0] + cell.centerX(), origin[1] + cell.centerY())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                downRawX = event.rawX
                downRawY = event.rawY
                longPressFired = false
                stoppedCoasting = scrolling && scroll.stop()
                touchingGrid = scrolling && gridArea().contains(x, y)
                if (touchingGrid) scroll.track(event)
                held = null
                pressedButton = BUTTON_NONE
                if (prevRect.contains(x, y)) {
                    pressedButton = BUTTON_PREV
                } else if (nextRect.contains(x, y)) {
                    pressedButton = BUTTON_NEXT
                } else if (deleteRect.contains(x, y)) {
                    pressedButton = BUTTON_DELETE
                } else if (closeRect.contains(x, y)) {
                    pressedButton = BUTTON_CLOSE
                } else if (allRect.contains(x, y)) {
                    pressedButton = BUTTON_ALL
                } else if (singleRect.contains(x, y)) {
                    pressedButton = BUTTON_SINGLE
                } else if (!stoppedCoasting) {
                    for (i in cells.indices) {
                        if (cells[i].contains(x, y)) {
                            held = cellIndices[i].let { PressedCandidate.at(it, candidates.getOrNull(it)?.text) }
                            mainHandler.postDelayed(longPressRunnable, 450)
                            break
                        }
                    }
                }
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (touchingGrid) drag(event)
                if (hypot(x - downX, y - downY) > ViewConfiguration.get(context).scaledTouchSlop) {
                    mainHandler.removeCallbacks(longPressRunnable)
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(longPressRunnable)
                if (touchingGrid && (scroll.dragging || stoppedCoasting)) {
                    endDrag()
                    return true
                }
                val dx = x - downX
                val dy = y - downY
                val upright = Math.abs(dy) > Math.abs(dx)
                val travel = if (upright) dy else dx
                if (!touchingGrid && Math.abs(travel) > (if (upright) height else width) * SWIPE_SHARE) {
                    if (travel < 0 && page + 1 < pageCount) {
                        turnTo(page + 1)
                    } else if (travel > 0 && page > 0) {
                        turnTo(page - 1)
                    }
                    held = null
                    pressedButton = BUTTON_NONE
                    invalidate()
                    return true
                }
                val button = pressedButton
                val idx = pressedIndex
                pressedButton = BUTTON_NONE
                held = null
                invalidate()
                if (longPressFired) return true
                if (button == BUTTON_PREV) {
                    if (page > 0) turnTo(page - 1)
                    invalidate()
                } else if (button == BUTTON_NEXT) {
                    if (page + 1 < pageCount) turnTo(page + 1)
                    invalidate()
                } else if (button == BUTTON_DELETE) {
                    listener?.onBackspace()
                } else if (button == BUTTON_CLOSE) {
                    listener?.onClose()
                } else if (button == BUTTON_ALL) {
                    choose(false)
                } else if (button == BUTTON_SINGLE) {
                    choose(true)
                } else if (idx >= 0) {
                    InputFeedbacks.sound(context, SoundEffect.STANDARD)
                    listener?.onCandidateSelected(idx)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(longPressRunnable)
                if (touchingGrid) endDrag()
                held = null
                pressedButton = BUTTON_NONE
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun drag(event: MotionEvent) {
        scroll.track(event)
        if (!scroll.dragging) {
            val travel = event.y - downY
            if (!scroll.drags(travel)) return
            mainHandler.removeCallbacks(longPressRunnable)
            held = null
            scroll.beginDrag(scroll.dragOrigin(downY, event.y))
        }
        scroll.dragTo(event.y)
        pageFromScroll()
    }

    private fun endDrag() {
        held = null
        if (scroll.dragging) scroll.release() else scroll.rest()
        invalidate()
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    @Suppress("DEPRECATION")
    private fun sp(value: Float): Float = value * resources.displayMetrics.scaledDensity

    private companion object {
        const val ROWS = 5
        const val SWIPE_SHARE = 0.15f
        const val TAPPABLE = 43.5f
        const val PAGING_COLUMN = 56f
        const val KEY_COLUMN = 64f
        const val UPRIGHT_WIDTH = 411f
        const val MAX_TEXT_CELL_SHARE = 0.65f
        const val HEADER = 42f
        const val TEXT_SP = 18f
        const val SEPARATOR_HALF_DP = 10f
        const val CELL_PADDING = 8f
        const val NOTE_ROOM = 11f
        const val BUTTON_NONE = 0
        const val BUTTON_PREV = 1
        const val BUTTON_NEXT = 2
        const val BUTTON_DELETE = 3
        const val BUTTON_CLOSE = 4
        const val BUTTON_SINGLE = 5
        const val BUTTON_ALL = 6
        const val SEGMENT = 52f
    }
}
