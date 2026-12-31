package app.msime.android.home

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import app.msime.android.theme.ThemeManager

internal class PresetThumbnail(
    private val colors: ThemeManager.Palette,
    private val edge: Int,
    private val selected: Boolean
) : Drawable() {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val restore = canvas.save()
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.scale(bounds.width() / 80f, bounds.height() / 66f)
        ink.style = Paint.Style.FILL
        ink.color = colors.keyboardColor
        canvas.drawRoundRect(1f, 1f, 79f, 65f, 15f, 15f, ink)
        ink.color = colors.accentKeyBackground
        canvas.drawRoundRect(7f, 8f, 23f, 14f, 3f, 3f, ink)
        for (row in 0..3) {
            val top = 19f + row * 11f
            val inset = if (row == 1) 11f else 7f
            val units = if (row == 1) 6 else 7
            val step = (83f - 2 * inset) / units
            var unit = 0
            while (unit < units) {
                val span = if (row == 3 && unit == 2) 3 else 1
                ink.color = when {
                    row == 3 && unit == units - 1 -> colors.accentKeyBackground
                    row >= 2 && (unit == 0 || unit == units - 1) -> colors.altKeyBackground
                    else -> colors.keyBackground
                }
                val left = inset + unit * step
                canvas.drawRoundRect(left, top, left + step * span - 3f, top + 7f, 2.5f, 2.5f, ink)
                unit += span
            }
        }
        ink.color = edge
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = if (selected) 2f else 1f
        canvas.drawRoundRect(1f, 1f, 79f, 65f, 15f, 15f, ink)
        canvas.restoreToCount(restore)
    }

    override fun setAlpha(alpha: Int) {
        ink.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        ink.colorFilter = filter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
