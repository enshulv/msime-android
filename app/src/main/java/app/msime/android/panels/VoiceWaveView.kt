package app.msime.android.panels

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow

private const val QUIET_DB = -46f
private const val LOUD_DB = -16f
private const val CONTRAST = 1.25f

internal fun waveSwing(level: Float): Float {
    if (level <= 0f) return 0f
    val decibels = 20f * log10(level.coerceAtMost(1f))
    return ((decibels - QUIET_DB) / (LOUD_DB - QUIET_DB)).coerceIn(0f, 1f).pow(CONTRAST)
}

internal class VoiceWaveView(context: Context, color: Int) : View(context) {
    private val levels = FloatArray(BARS)
    private val drawn = FloatArray(BARS)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeCap = Paint.Cap.ROUND
    }

    fun push(level: Float) {
        levels.copyInto(levels, 0, 1)
        levels[BARS - 1] = waveSwing(level)
        invalidate()
    }

    fun reset() {
        levels.fill(0f)
        drawn.fill(0f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val step = width / BARS.toFloat()
        paint.strokeWidth = step / 2
        val middle = height / 2f
        val moving = follow()
        for ((index, level) in drawn.withIndex()) {
            val x = step * index + step / 2
            val half = maxOf(1f, level * (middle - paint.strokeWidth / 2))
            canvas.drawLine(x, middle - half, x, middle + half, paint)
        }
        if (moving) postInvalidateOnAnimation()
    }

    private fun follow(): Boolean {
        val share = if (ValueAnimator.areAnimatorsEnabled()) EASE else 1f
        var moving = false
        for (index in drawn.indices) {
            val gap = levels[index] - drawn[index]
            val near = abs(gap) < SETTLED
            drawn[index] = if (near) levels[index] else drawn[index] + gap * share
            moving = moving || !near
        }
        return moving
    }

    private companion object {
        const val BARS = 40
        const val EASE = 0.45f
        const val SETTLED = 0.01f
    }
}
