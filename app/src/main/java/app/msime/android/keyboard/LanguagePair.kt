/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils

private const val SHOWN_SP = 16f
private const val OTHER_SP = 11f
private const val GAP_DP = 1f
private const val SIDE_DP = 5f
private const val SWAP_MILLIS = 140L
private const val FAINT_ALPHA = 0.55f
private const val ALPHA_STEP = 0.05f
private const val LEAST_CONTRAST = 3.0
private const val OPAQUE = 255

internal fun faintInk(ink: Int, face: Int, behind: Int): Int {
    val ground = ColorUtils.compositeColors(face, ColorUtils.setAlphaComponent(behind, OPAQUE))
    var share = FAINT_ALPHA
    while (share < 1f) {
        val faint = ColorUtils.compositeColors(ColorUtils.setAlphaComponent(ink, (share * OPAQUE).toInt()), ground)
        if (ColorUtils.calculateContrast(faint, ground) >= LEAST_CONTRAST) return faint
        share += ALPHA_STEP
    }
    return ColorUtils.compositeColors(ink, ground)
}

internal class LanguagePair(private val redraw: () -> Unit) {
    private var progress = 1f
    private var running: ValueAnimator? = null

    val swapping: Boolean get() = progress < 1f

    fun changed(from: String?, to: String) {
        running?.cancel()
        progress = 1f
        if (from != to || !ValueAnimator.areAnimatorsEnabled()) return
        progress = 0f
        running = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SWAP_MILLIS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedFraction
                redraw()
            }
            start()
        }
    }

    fun draw(
        canvas: Canvas,
        paint: Paint,
        key: RectF,
        badges: Pair<String, String>,
        inks: Pair<Int, Int>,
        scale: Scale
    ) {
        val (shown, other) = badges
        val (ink, faint) = inks
        val density = scale.density
        val sp = scale.sp
        val gap = GAP_DP * density
        fun wide(text: String, size: Float): Float {
            paint.textSize = size
            return paint.measureText(text)
        }
        val room = key.width() - 2 * SIDE_DP * density
        val asked = wide(shown, SHOWN_SP * sp) + gap + wide(other, OTHER_SP * sp)
        val fit = minOf(1f, room / asked)
        val big = SHOWN_SP * sp * fit
        val small = OTHER_SP * sp * fit
        paint.textSize = big
        val metrics = paint.fontMetrics
        val baseline = key.centerY() - (metrics.ascent + metrics.descent) / 2f
        val shownWide = wide(shown, big)
        val otherWide = wide(other, small)
        val start = key.centerX() - (shownWide + gap + otherWide) / 2f
        val shownCentre = start + shownWide / 2f
        val otherCentre = start + shownWide + gap + otherWide / 2f
        fun between(from: Float, to: Float) = from + (to - from) * progress
        paint.textSize = between(big, small)
        paint.color = if (swapping) ink else faint
        canvas.drawText(other, between(shownCentre, otherCentre), baseline, paint)
        paint.textSize = between(small, big)
        paint.color = ink
        canvas.drawText(shown, between(otherCentre, shownCentre), baseline, paint)
    }

    class Scale(val density: Float, val sp: Float)
}

internal fun fittingLabel(full: String, short: String, room: Float, measure: (String) -> Float): String =
    if (measure(full) <= room) full else short
