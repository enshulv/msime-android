/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.animation.DecelerateInterpolator
import app.msime.android.theme.Fonts
import app.msime.android.theme.Ui
import kotlin.math.ceil

private const val SIZE_DP = 24f
private const val SWAP_MILLIS = 140L
private const val SWAP_FROM_SCALE = 0.6f
private const val GLYPH_SHARE = 0.8f
private const val OPAQUE = 255
private const val WORD_SP = 15f

class ToolDrawable(context: Context, val icon: ToolIcon) : Drawable() {
    private val size = Ui.dp(context, SIZE_DP)
    private val face: Drawable = when (icon) {
        is ToolIcon.Image -> checkNotNull(context.getDrawable(icon.drawable)).mutate()
        is ToolIcon.Glyph -> GlyphDrawable(context, context.getString(icon.text))
        is ToolIcon.Word -> WordDrawable(context, context.getString(icon.text))
    }
    private var leaving: Drawable? = null
    private var progress = 1f
    private var opacity = OPAQUE

    val swapping: Boolean get() = leaving != null

    fun swapFrom(previous: ToolDrawable) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        leaving = previous.face
        leaving?.bounds = bounds
        progress = 0f
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SWAP_MILLIS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                progress = it.animatedFraction
                if (progress >= 1f) leaving = null
                invalidateSelf()
            }
            start()
        }
    }

    override fun draw(canvas: Canvas) {
        leaving?.let {
            it.alpha = (opacity * (1f - progress)).toInt()
            it.draw(canvas)
        }
        val scale = if (swapping) SWAP_FROM_SCALE + (1f - SWAP_FROM_SCALE) * progress else 1f
        face.alpha = (opacity * if (swapping) progress else 1f).toInt()
        val saved = canvas.save()
        canvas.scale(scale, scale, bounds.exactCenterX(), bounds.exactCenterY())
        face.draw(canvas)
        canvas.restoreToCount(saved)
    }

    override fun onBoundsChange(bounds: Rect) {
        face.bounds = bounds
        leaving?.bounds = bounds
    }

    override fun getIntrinsicWidth(): Int = if (face is WordDrawable) face.intrinsicWidth else size

    override fun getIntrinsicHeight(): Int = if (face is WordDrawable) face.intrinsicHeight else size

    override fun setAlpha(alpha: Int) {
        opacity = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        face.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private class GlyphDrawable(context: Context, private val text: String) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Ui.medium(context)
    }
    private val ink = Rect()

    override fun draw(canvas: Canvas) {
        paint.textSize = bounds.height() * GLYPH_SHARE
        paint.getTextBounds(text, 0, text.length, ink)
        canvas.drawText(text, bounds.exactCenterX(), bounds.exactCenterY() - ink.exactCenterY(), paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private class WordDrawable(context: Context, private val word: String) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Fonts.regular(context)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, WORD_SP, context.resources.displayMetrics)
    }

    override fun draw(canvas: Canvas) {
        val metrics = paint.fontMetrics
        val baseline = bounds.exactCenterY() - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(word, bounds.exactCenterX(), baseline, paint)
    }

    override fun getIntrinsicWidth(): Int = ceil(paint.measureText(word)).toInt()

    override fun getIntrinsicHeight(): Int = ceil(paint.fontSpacing).toInt()

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
