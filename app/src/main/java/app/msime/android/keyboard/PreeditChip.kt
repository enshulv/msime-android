package app.msime.android.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.res.ResourcesCompat
import app.msime.android.R
import app.msime.android.theme.ThemeManager

class PreeditChip @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var text = ""

    init {
        val pal = ThemeManager.keyboardPalette(context)
        bgPaint.color = pal.barColor
        textPaint.color = pal.candidateText
        textPaint.textAlign = Paint.Align.LEFT
        val noto = ResourcesCompat.getFont(context, R.font.noto_sans_sc_regular)
        if (noto != null) textPaint.typeface = noto
    }

    fun refreshColors() {
        val pal = ThemeManager.keyboardPalette(context)
        bgPaint.color = pal.barColor
        textPaint.color = pal.candidateText
        invalidate()
    }

    fun setText(value: String?) {
        val next = value ?: ""
        if (next == text) return
        text = next
        requestLayout()
        invalidate()
    }

    fun getText(): String = text

    @Suppress("DEPRECATION")
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val density = resources.displayMetrics.density
        textPaint.textSize = 15f * resources.displayMetrics.scaledDensity
        val textWidth = textPaint.measureText(text)
        val width = Math.ceil((textWidth + 25f * density).toDouble()).toInt()
        val height = Math.round(24f * density)
        setMeasuredDimension(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = dp(8f)
        val rect = RectF(0f, 0f, w + radius, h + radius)
        canvas.save()
        canvas.clipRect(0f, 0f, w, h)
        canvas.drawRoundRect(rect, radius, radius, bgPaint)
        canvas.restore()
        if (text.isEmpty()) return
        val baseline = h / 2f - (textPaint.fontMetrics.ascent + textPaint.fontMetrics.descent) / 2f
        canvas.drawText(text, dp(11f), baseline, textPaint)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density
}
