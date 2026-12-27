/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2024 Fcitx5 for Android Contributors
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Candidate strip: label / text / comment layout and press highlight adapted
 * from fcitx5-android input/candidates/CandidateItemUi.kt and
 * HorizontalCandidateViewAdapter.kt.
 */
package app.msime.android.keyboard

import android.content.Context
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
import android.view.accessibility.AccessibilityNodeProvider
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingsStore
import app.msime.android.theme.Fonts
import app.msime.android.theme.ThemeManager
import kotlin.math.abs
import kotlin.math.min

class CandidateView : View {
    interface Listener {
        fun onCandidateSelected(indexInAll: Int)
        fun onCandidateLongPress(indexInAll: Int, text: String, rawX: Float, rawY: Float)
        fun onExpand()
    }

    private var colorText = 0
    private var colorLabel = 0
    private var colorComment = 0
    private var colorDivider = 0
    private var colorArrow = 0
    private var colorHighlight = 0
    private var colorBar = 0

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val commentPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val barPaint = Paint()

    private var regularTypeface: Typeface = Typeface.DEFAULT
    private var mediumTypeface: Typeface = Typeface.DEFAULT_BOLD
    private var iconExpandMore: Drawable? = null
    private var iconChevronLeft: Drawable? = null
    private var iconChevronRight: Drawable? = null

    var candidates: List<MsimeEngine.Candidate> = ArrayList()
        private set
    var style = CandidateStyle()
        set(value) {
            field = value
            split = null
            invalidate()
        }
    private var preedit = ""
    var page = 0
        private set
    private var pageSize = 6
    var highlighted = -1
        private set
    private var split: CandidatePages? = null
    val pages: CandidatePages
        get() = split
            ?: CandidatePages(candidates.size, if (unnumberedFirst) 1 else 0, ::lengthOfPage).also { split = it }
    val pageLength: Int
        get() = pageSize
    private val shownCandidates: List<MsimeEngine.Candidate>
        get() = candidates.subList(pages.startOf(page), pages.end(page))
    val shownLabels: List<String>
        get() = shownCandidates.map { it.label }
    private val markedSlot: Int
        get() = (highlighted - pages.startOf(page)).takeIf { highlighted >= 0 && it in shownCandidates.indices } ?: -1
    val shownHighlight: Int
        get() = when {
            markedSlot >= 0 -> markedSlot
            page == 0 && candidates.isNotEmpty() -> 0
            else -> -1
        }
    private var showComment = true
    var comment: (MsimeEngine.Candidate) -> String = { it.annotation }
    var onPageChanged: () -> Unit = {}
    var unnumberedFirst = false
        set(value) {
            if (field == value) return
            field = value
            split = null
        }
    var numberByPage = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private var listener: Listener? = null
    private var pressedIndex = -1
    private var downX = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var longPressFired = false

    private val spoken = SpokenNodes(this, ::spokenSlots)
    var secretField = false
        set(value) {
            field = value
            spoken.changed()
        }
    private val leftArrow = RectF()
    private val rightArrow = RectF()
    private val expandRect = RectF()
    private val slots = ArrayList<RectF>()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val longPressRunnable = Runnable {
        val listener = listener
        if (pressedIndex >= 0 && pressedIndex < candidates.size && listener != null) {
            longPressFired = true
            listener.onCandidateLongPress(pressedIndex, candidates[pressedIndex].text, downRawX, downRawY)
        }
    }

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) {
        init(context)
    }

    constructor(context: Context) : super(context) {
        init(context)
    }

    private fun init(context: Context) {
        readSettings(context)
        applyPalette(context)
        setBackgroundColor(android.graphics.Color.TRANSPARENT)
        textPaint.textAlign = Paint.Align.CENTER
        labelPaint.textAlign = Paint.Align.LEFT
        commentPaint.textAlign = Paint.Align.CENTER
        dividerPaint.color = colorDivider
        loadFonts(context)
        iconExpandMore = ContextCompat.getDrawable(context, R.drawable.ic_material_expand_more)
        iconChevronLeft = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_left)
        iconChevronRight = ContextCompat.getDrawable(context, R.drawable.ic_material_chevron_right)
    }

    private var chosenLook: ChosenLook? = null

    private fun loadFonts(context: Context) {
        regularTypeface = Fonts.regular(context)
        mediumTypeface = Fonts.medium(context)
        textPaint.typeface = regularTypeface
        labelPaint.typeface = regularTypeface
        commentPaint.typeface = regularTypeface
    }

    private fun readSettings(context: Context) {
        val settings = SettingsStore(context)
        showComment = settings.showCandidateComment()
    }

    fun label(slot: Int): String? {
        val index = pages.startOf(page) + slot
        val number = if (numberByPage) pages.numberOnPage(page, index) else pages.numberInList(index)
        return number?.toString()
    }

    fun highlight(index: Int) {
        highlighted = index
        page = pages.pageOf(index)
        invalidate()
    }

    fun refreshColors() {
        readSettings(context)
        applyPalette(context)
        loadFonts(context)
        split = null
        spoken.changed()
        invalidate()
    }

    private fun applyPalette(context: Context) {
        val pal = ThemeManager.keyboardPalette(context)
        colorText = pal.candidateText
        colorLabel = pal.candidateLabel
        colorComment = pal.candidateComment
        colorDivider = pal.divider
        colorArrow = pal.candidateText
        colorHighlight = pal.keyPressHighlight
        colorBar = pal.barColor
        chosenLook = ChosenLook.of(context)
        dividerPaint.color = colorDivider
    }

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setCandidates(preedit: String?, candidates: List<MsimeEngine.Candidate>?, unnumbered: Boolean = false) {
        unnumberedFirst = unnumbered
        this.preedit = preedit ?: ""
        if (candidates?.map { it.text } != this.candidates.map { it.text }) {
            highlighted = -1
            page = 0
        }
        this.candidates = candidates ?: ArrayList()
        split = null
        keepPageInRange()
        spoken.changed()
        invalidate()
    }

    fun resetPage() {
        page = 0
        highlighted = -1
        spoken.changed()
        invalidate()
    }

    val browsing: Boolean
        get() = page > 0 || pressedIndex >= 0

    val pageCount: Int
        get() = maxOf(1, pages.count)

    private fun keepPageInRange() {
        if (pages.start(page) == null) page = 0
    }

    private fun rightReserve(multiPage: Boolean) = dp(if (multiPage) 68f else 47f)

    private fun leftReserve(page: Int) = if (page > 0) dp(24f) else 0f

    private fun fitsOnOnePage(): Boolean {
        if (candidates.size > pageSize) return false
        var room = width - rightReserve(false)
        return candidates.indices.all {
            room -= need(it)
            room >= 0f
        }
    }

    private fun lengthOfPage(start: Int, page: Int): Int {
        if (width == 0) return pageSize
        val count = minOf(pageSize, candidates.size - start)
        val usable = width - rightReserve(!fitsOnOnePage()) - leftReserve(page)
        var used = need(start)
        if ((start until start + count).all { need(it) <= usable / count }) return count
        var length = 1
        while (length < count && used + need(start + length) <= usable) used += need(start + length++)
        return length
    }

    private fun need(index: Int): Float {
        val padding = prepareText(index)
        return maxOf(textPaint.measureText(candidates[index].label) + padding, dp(MIN_CELL_DP))
    }

    private fun prepareText(index: Int): Float {
        val label = candidates[index].label
        textPaint.typeface = if (index == 0) mediumTypeface else regularTypeface
        val length = label.codePointCount(0, label.length)
        textPaint.textSize = minOf(sp(style.textSizeSp(length)), height * MAX_TEXT_ROW_SHARE)
        val usual = dp(CandidateStyle().textSizeSp(length))
        if (showComment) {
            val baseline = commentBaseline()
            val center = height / 2f - dp(6f)
            textPaint.textSize = textPaint.sizeAboveReading(
                deepestReference(label),
                regularTypeface,
                center,
                commentPaint,
                baseline,
                dp(1f),
                usual
            )
        }
        if (abs(textPaint.textSize - usual) < 0.5f) return dp(CELL_PADDING_DP)
        labelPaint.textSize = resources.smallTextSize(9f)
        return 2 * (dp(4f) + labelPaint.measureText(WIDEST_NUMBER) + dp(1f))
    }

    private fun commentBaseline(): Float {
        commentPaint.typeface = regularTypeface
        commentPaint.textSize = resources.smallTextSize(9f)
        return height - (height - dp(ROW_DP)) / 2f - dp(7f) - commentPaint.fontMetrics.descent
    }

    private fun cellWidths(start: Int, count: Int, usable: Float): FloatArray {
        val equal = usable / count
        val needs = FloatArray(count) { need(start + it) }
        if (needs.all { it <= equal }) return FloatArray(count) { equal }
        if (count == 1) return floatArrayOf(usable)
        val spare = maxOf(0f, usable - needs.sum()) / count
        return FloatArray(count) { needs[it] + spare }
    }

    fun visibleCandidates(): List<MsimeEngine.Candidate> = shownCandidates

    fun nextPage() {
        if (pages.start(page + 1) != null) {
            turnTo(page + 1)
        }
    }

    fun prevPage() {
        if (page > 0) turnTo(page - 1)
    }

    private fun turnTo(target: Int) {
        page = target
        spoken.changed()
        invalidate()
        onPageChanged()
    }

    private val wheel = WheelPaging()

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!style.swipePaging || candidates.isEmpty() || !event.isWheelScroll) return super.onGenericMotionEvent(event)
        when (wheel.pagesFor(event)) {
            1 -> nextPage()
            -1 -> prevPage()
        }
        return true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            MeasureSpec.getSize(heightMeasureSpec)
        } else {
            Math.round(dp(ROW_DP))
        }
        setMeasuredDimension(width, height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val usable = w - rightReserve(candidates.size > pageSize)
        pageSize = maxOf(4, minOf(8, Math.round(usable / dp(60f))))
        split = null
        if (highlighted >= 0) page = pages.pageOf(highlighted)
        keepPageInRange()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint(canvas)
        spoken.drawn()
    }

    private fun paint(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val multiPage = !fitsOnOnePage()
        val rightReserve = rightReserve(multiPage)
        val leftReserve = leftReserve(page)
        if (chosenLook != null && (candidates.isNotEmpty() || preedit.isNotEmpty())) {
            barPaint.color = colorBar
            canvas.drawRect(leftReserve, 0f, w - rightReserve, h, barPaint)
            canvas.drawRect(w - rightReserve, 0f, w - rightReserve + maxOf(1f, dp(0.7f)), h, dividerPaint)
        }
        leftArrow.set(0f, 0f, leftReserve, h)
        rightArrow.set(w - rightReserve, 0f, w - dp(44f), h)
        expandRect.set(w - dp(44f), 0f, w, h)
        slots.clear()

        val chevronLeft = iconChevronLeft
        if (page > 0 && chevronLeft != null) {
            drawCentered(canvas, chevronLeft, leftArrow, colorArrow, 12f)
        }
        val chevronRight = iconChevronRight
        if (multiPage && pages.start(page + 1) != null && chevronRight != null) {
            drawCentered(canvas, chevronRight, rightArrow, colorArrow, 12f)
        }
        val expandMore = iconExpandMore
        if (expandMore != null) {
            val half = dp(12f)
            val cx = w - dp(22f)
            expandMore.setTint(colorArrow)
            expandMore.setBounds(
                Math.round(cx - half),
                Math.round(h / 2f - half),
                Math.round(cx + half),
                Math.round(h / 2f + half)
            )
            expandMore.draw(canvas)
        }

        val shown = shownCandidates
        val marked = markedSlot
        if (candidates.isEmpty()) {
            textPaint.color = colorText
            textPaint.typeface = regularTypeface
            textPaint.textSize = sp(17f)
            val fm = textPaint.fontMetrics
            canvas.drawText(
                preedit,
                (leftReserve + w - rightReserve) / 2f,
                h / 2f - (fm.ascent + fm.descent) / 2f,
                textPaint
            )
            return
        }
        val start = pages.startOf(page)
        val count = shown.size
        val widths = cellWidths(start, count, w - rightReserve - leftReserve)
        val dividerHeight = dp(24f)
        val dividerTop = h / 2f - dividerHeight / 2f
        val inset = (h - dp(ROW_DP)) / 2f
        val stroke = maxOf(1f, dp(0.7f))
        var right = leftReserve
        for (i in 0 until count) {
            val allIndex = start + i
            val candidate = shown[i]
            val cellWidth = widths[i]
            val left = right
            right = left + cellWidth
            val slot = RectF(left, 0f, right, h)
            slots.add(slot)
            val chosen = allIndex == pages.selected(highlighted)
            val note = if (showComment && cellWidth > dp(48f)) comment(candidate) else ""
            val hasComment = note.isNotEmpty()
            val look = chosenLook
            val touched = allIndex == pressedIndex || i == marked
            if (look != null) {
                val full = h - 2 * (inset + dp(4f))
                val tall = if (hasComment) full else min(full, dp(28f))
                val box = RectF(slot.left, (h - tall) / 2f, slot.right, (h + tall) / 2f)
                box.inset(dp(2f), 0f)
                look.paint(canvas, box, chosen, touched, dp(9f), dp(6f))
            } else if (touched || (chosen && style.firstBackground)) {
                paint.color = ColorUtils.compositeColors(colorHighlight, colorBar)
                canvas.drawRect(slot, paint)
            }
            if (i > 0) {
                canvas.drawRect(
                    left - stroke / 2f,
                    dividerTop,
                    left + stroke / 2f,
                    dividerTop + dividerHeight,
                    dividerPaint
                )
            }
            val number = label(i)
            if (number != null) {
                labelPaint.color = colorLabel
                labelPaint.typeface = regularTypeface
                labelPaint.textSize = resources.smallTextSize(9f)
                canvas.drawText(number, left + dp(4f), inset + dp(15f), labelPaint)
            }
            textPaint.color = style.textColor(chosen, look?.takeIf { chosen }?.text ?: colorText)
            val padding = prepareText(allIndex)
            if (look != null && chosen) textPaint.typeface = mediumTypeface
            val fm = textPaint.fontMetrics
            var cy = h / 2f - (fm.ascent + fm.descent) / 2f
            if (hasComment) cy -= dp(6f)
            val room = cellWidth - padding
            val shownText = textPaint.fit(candidate.label, room, resources.smallTextSize(12f))
            canvas.drawText(shownText, slot.centerX(), cy, textPaint)
            if (hasComment) {
                commentPaint.color = colorComment
                val baseline = commentBaseline()
                val comment = commentPaint.fit(note, cellWidth - dp(CELL_PADDING_DP), commentPaint.textSize)
                canvas.drawText(comment, slot.centerX(), baseline, commentPaint)
            }
        }
    }

    private fun drawCentered(canvas: Canvas, drawable: Drawable, area: RectF, color: Int, halfDp: Float) {
        val half = dp(halfDp)
        drawable.setTint(color)
        drawable.setBounds(
            Math.round(area.centerX() - half),
            Math.round(area.centerY() - half),
            Math.round(area.centerX() + half),
            Math.round(area.centerY() + half)
        )
        drawable.draw(canvas)
    }

    private fun slotAt(x: Float, y: Float): Int {
        for (i in slots.indices) {
            if (slots[i].contains(x, y)) return pages.startOf(page) + i
        }
        return -1
    }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = spoken

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        spoken.hover(event) || super.dispatchHoverEvent(event)

    private fun spokenSlots(): List<SpokenNode> {
        val start = pages.startOf(page)
        val hidden = withheldFromSpeech(context, secretField)
        val words = slots.take(shownCandidates.size).mapIndexed { i, slot ->
            val candidate = shownCandidates[i]
            val note = if (showComment) comment(candidate) else ""
            val said = listOf(candidate.label, note).filter { it.isNotEmpty() }.joinToString("，")
            SpokenNode(
                bounds = slot,
                name = if (hidden) context.getString(R.string.key_spoken_hidden) else said,
                click = { listener?.onCandidateSelected(start + i) },
                longClick = if (hidden) null else ({ pressLong(start + i, slot) }),
                selected = i == shownHighlight,
                content = listOf(candidate.text, said)
            )
        }
        val back = arrow(leftArrow, page > 0, R.string.candidates_spoken_previous, ::prevPage)
        val more = !fitsOnOnePage() && pages.start(page + 1) != null
        val forward = arrow(rightArrow, more, R.string.candidates_spoken_next, ::nextPage)
        val expand = arrow(expandRect, true, R.string.candidates_spoken_expand) { listener?.onExpand() }
        val typing = SpokenNode(
            bounds = RectF(leftArrow.right, 0f, rightArrow.left, height.toFloat()),
            name = if (hidden) context.getString(R.string.key_spoken_hidden) else preedit,
            click = { listener?.onExpand() },
            content = listOf("typing", preedit)
        ).takeIf { candidates.isEmpty() && preedit.isNotEmpty() }
        return listOfNotNull(back, typing) + words + listOfNotNull(forward, expand)
    }

    private fun arrow(area: RectF, shown: Boolean, name: Int, press: () -> Unit): SpokenNode? =
        SpokenNode(area, context.getString(name), press).takeIf { shown && !area.isEmpty }

    private fun pressLong(index: Int, slot: RectF) {
        val origin = IntArray(2).also(::getLocationOnScreen)
        val word = candidates.getOrNull(index) ?: return
        listener?.onCandidateLongPress(index, word.text, origin[0] + slot.centerX(), origin[1] + slot.centerY())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downRawX = event.rawX
                downRawY = event.rawY
                longPressFired = false
                if (leftArrow.contains(x, y) || expandRect.contains(x, y) || rightArrow.contains(x, y)) {
                    pressedIndex = -1
                    return true
                }
                pressedIndex = slotAt(x, y)
                if (pressedIndex >= 0) mainHandler.postDelayed(longPressRunnable, 450)
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(longPressRunnable)
                val dx = x - downX
                if (Math.abs(dx) > width * 0.12f) {
                    if (style.swipePaging) {
                        if (dx < 0) nextPage() else prevPage()
                    }
                    pressedIndex = -1
                    invalidate()
                    return true
                }
                if (expandRect.contains(x, y)) {
                    pressedIndex = -1
                    invalidate()
                    listener?.onExpand()
                    return true
                }
                if (leftArrow.contains(x, y)) {
                    prevPage()
                    pressedIndex = -1
                    invalidate()
                    return true
                }
                if (rightArrow.contains(x, y)) {
                    nextPage()
                    pressedIndex = -1
                    invalidate()
                    return true
                }
                val index = slotAt(x, y)
                val pressed = pressedIndex
                pressedIndex = -1
                invalidate()
                if (longPressFired) return true
                val listener = listener
                if (index >= 0 && listener != null) {
                    listener.onCandidateSelected(index)
                } else if (pressed < 0 && listener != null && candidates.isEmpty() && preedit.isNotEmpty()) {
                    listener.onExpand()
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

    private companion object {
        const val ROW_DP = 52f
        const val MAX_TEXT_ROW_SHARE = 0.65f
        const val CELL_PADDING_DP = 8f
        const val MIN_CELL_DP = 49f
        const val WIDEST_NUMBER = "8"
    }
}
