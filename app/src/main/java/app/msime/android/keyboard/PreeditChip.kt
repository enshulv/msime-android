package app.msime.android.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.msime.android.R
import app.msime.android.theme.ThemeManager
import kotlin.math.abs

private const val TEXT_START = 16f
private const val TEXT_SP = 15f
private const val BASELINE_DP = 15.3f
private const val ELLIPSIS = "…"
private const val TEXT_END = 9f
private const val TEXT_SHARE = 0.8f

class PreeditChip @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    companion object {
        const val ROW_DP = 20f
    }

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var text = ""
    private var caret: Int? = null
    var underlined = 0
        private set
    var swapped: List<Int> = emptyList()
        private set
    var onTap: ((Int) -> Unit)? = null
    var secretField = false

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    init {
        val pal = ThemeManager.keyboardPalette(context)
        bgPaint.color = pal.barColor
        textPaint.color = pal.candidateText
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.strokeWidth = resources.displayMetrics.density
        textPaint.typeface = ThemeManager.keyboardTypeface(context, false)
    }

    fun refreshColors() {
        val pal = ThemeManager.keyboardPalette(context)
        bgPaint.color = pal.barColor
        textPaint.color = pal.candidateText
        textPaint.typeface = ThemeManager.keyboardTypeface(context, false)
        requestLayout()
        invalidate()
    }

    fun setText(value: String?, caretAt: Int? = null, underline: Int = 0, swapped: List<Int> = emptyList()) {
        val next = value ?: ""
        val nextCaret = caretAt?.coerceIn(0, next.length)
        val nextUnderline = underline.coerceIn(0, next.length)
        if (next == text && nextCaret == caret && nextUnderline == underlined && swapped == this.swapped) return
        underlined = nextUnderline
        this.swapped = swapped
        text = next
        sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        caret = nextCaret
        requestLayout()
        invalidate()
    }

    fun getText(): String = text

    private fun spokenText(): String = if (text.isNotEmpty() && withheldFromSpeech(context, secretField)) {
        context.getString(R.string.key_spoken_hidden)
    } else {
        text
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.contentDescription = spokenText()
    }

    override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) {
        super.onInitializeAccessibilityEvent(event)
        event.contentDescription = spokenText()
    }

    @Suppress("DEPRECATION")
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val density = resources.displayMetrics.density
        textPaint.textSize = minOf(TEXT_SP * resources.displayMetrics.scaledDensity, ROW_DP * density * TEXT_SHARE)
        val textWidth = textPaint.measureText(text)
        val natural = Math.ceil((textWidth + (TEXT_START + TEXT_END) * density).toDouble()).toInt()
        val width = if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            natural
        } else {
            MeasureSpec.getSize(widthMeasureSpec)
        }
        val height = Math.round(ROW_DP * density)
        setMeasuredDimension(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        if (text.isEmpty()) return
        val baseline = dp(BASELINE_DP)
        val from = shownFrom()
        val shown = shownText(from)
        canvas.drawText(shown, dp(TEXT_START), baseline, textPaint)
        if (underlined > from) {
            val end =
                dp(TEXT_START) +
                    textPaint.measureText(shown, 0, underlined - from + shown.length - (text.length - from))
            canvas.drawLine(dp(TEXT_START), h - dp(1.5f), end, h - dp(1.5f), textPaint)
        }
        val lead = shown.length - (text.length - from)
        for (letter in swapped) {
            if (letter < from || letter >= text.length) continue
            val start = dp(TEXT_START) + textPaint.measureText(shown, 0, letter - from + lead)
            val end = dp(TEXT_START) + textPaint.measureText(shown, 0, letter - from + lead + 1)
            canvas.drawLine(start, h - dp(1.5f), end, h - dp(1.5f), textPaint)
        }
        val at = caret ?: return
        val x = dp(TEXT_START) + textPaint.measureText(shown, 0, at - from + shown.length - (text.length - from))
        canvas.drawRect(x, dp(2f), x + dp(1.5f), h - dp(2f), textPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val listener = onTap
        if (listener == null || caret == null) return super.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) listener(indexAt(event.x))
        return true
    }

    private fun room(): Float = width - dp(TEXT_START + TEXT_END)

    private fun shownFrom(): Int {
        if (textPaint.measureText(text) <= room()) return 0
        val tail = textPaint.tailStart(text, room() - textPaint.measureText(ELLIPSIS))
        return minOf(tail, caret ?: tail)
    }

    private fun shownText(from: Int): String = if (from == 0) text else ELLIPSIS + text.substring(from)

    private fun indexAt(x: Float): Int {
        val target = x - dp(TEXT_START)
        val from = shownFrom()
        val shown = shownText(from)
        val lead = shown.length - (text.length - from)
        return (from..text.length).minBy { abs(textPaint.measureText(shown, 0, it - from + lead) - target) }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
