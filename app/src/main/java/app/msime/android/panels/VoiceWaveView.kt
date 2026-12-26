package app.msime.android.panels

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.sqrt

internal class VoiceWaveView(context: Context, color: Int) : View(context) {
    private val levels = FloatArray(BARS)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeCap = Paint.Cap.ROUND
    }

    fun push(level: Float) {
        levels.copyInto(levels, 0, 1)
        levels[BARS - 1] = sqrt(level.coerceIn(0f, 1f))
        invalidate()
    }

    fun reset() {
        levels.fill(0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val step = width / BARS.toFloat()
        paint.strokeWidth = step / 2
        val middle = height / 2f
        for ((index, level) in levels.withIndex()) {
            val x = step * index + step / 2
            val half = maxOf(1f, level * (middle - paint.strokeWidth))
            canvas.drawLine(x, middle - half, x, middle + half, paint)
        }
    }

    private companion object {
        const val BARS = 40
    }
}
