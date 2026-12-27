/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinPattern
import app.msime.android.skin.SkinPhoto
import app.msime.android.skin.opaque
import kotlin.math.max
import kotlin.math.roundToInt

private const val DOT_DIAMETER_DP = 1.5f
private const val DOT_ORIGIN_DP = 8f
private const val DOT_STEP_DP = 16f
private const val GRID_STEP_DP = 20f
private const val GRID_WIDTH_DP = 0.5f
private const val WAVE_WIDTH_DP = 2f
private const val WAVE_FIRST_DP = -100f
private const val WAVE_STEP_DP = 24f
private const val WAVE_FIRST_PULL_DP = -90f
private const val WAVE_SECOND_PULL_DP = 20f
private const val WAVE_END_DP = -70f

class Backdrop(
    val design: SkinDesign,
    private val density: Float,
    private val photos: (SkinPhoto, () -> Unit) -> Bitmap? = SkinPhotos::held
) : Drawable() {
    private val base = Paint().apply { color = design.background.opaque() }
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint().apply { color = (design.photoShade * 255).roundToInt() shl 24 }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ((design.patternOpacity * 255).roundToInt() shl 24) or (design.accent and 0xFFFFFF)
        style = if (design.pattern == SkinPattern.DOTS) Paint.Style.FILL else Paint.Style.STROKE
        strokeWidth = density * if (design.pattern == SkinPattern.WAVES) WAVE_WIDTH_DP else GRID_WIDTH_DP
    }
    private val pattern = Path()
    private val placement = Matrix()
    private var picture: Bitmap? = null

    override fun onBoundsChange(bounds: Rect) {
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        if (width <= 0f || height <= 0f) return
        shadeBase(width, height)
        placePhoto(width, height)
        trace(width, height)
    }

    override fun draw(canvas: Canvas) {
        val width = bounds.width().toFloat()
        val height = bounds.height().toFloat()
        val saved = canvas.save()
        canvas.clipRect(bounds)
        canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
        canvas.drawRect(0f, 0f, width, height, base)
        picture?.let {
            canvas.drawBitmap(it, placement, image)
            canvas.drawRect(0f, 0f, width, height, shade)
        }
        if (design.pattern != SkinPattern.NONE) canvas.drawPath(pattern, ink)
        canvas.restoreToCount(saved)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE

    private fun shadeBase(width: Float, height: Float) {
        val end = design.gradientEnd ?: return
        val across = design.gradientHorizontal
        base.shader = LinearGradient(
            0f,
            0f,
            if (across) width else 0f,
            if (across) 0f else height,
            design.background.opaque(),
            end.opaque(),
            Shader.TileMode.CLAMP
        )
    }

    private fun placePhoto(width: Float, height: Float) {
        val bitmap = design.photo?.let { photos(it, ::replacePhoto) }
        picture = bitmap
        if (bitmap == null) return
        val scale = max(width / bitmap.width, height / bitmap.height)
        val position = design.photoPosition.toFloat()
        placement.setScale(scale, scale)
        placement.postTranslate((width - bitmap.width * scale) * position, (height - bitmap.height * scale) * position)
    }

    private fun replacePhoto() {
        placePhoto(bounds.width().toFloat(), bounds.height().toFloat())
        invalidateSelf()
    }

    private fun trace(width: Float, height: Float) {
        pattern.rewind()
        when (design.pattern) {
            SkinPattern.NONE -> Unit
            SkinPattern.DOTS -> dots(width, height)
            SkinPattern.GRID -> grid(width, height)
            SkinPattern.WAVES -> waves(width, height)
        }
    }

    private fun dots(width: Float, height: Float) {
        val radius = DOT_DIAMETER_DP * density / 2f
        val step = DOT_STEP_DP * density
        var x = DOT_ORIGIN_DP * density
        while (x < width) {
            var y = DOT_ORIGIN_DP * density
            while (y < height) {
                pattern.addCircle(x + radius, y + radius, radius, Path.Direction.CW)
                y += step
            }
            x += step
        }
    }

    private fun grid(width: Float, height: Float) {
        val step = GRID_STEP_DP * density
        var x = 0f
        while (x <= width) {
            pattern.moveTo(x, 0f)
            pattern.lineTo(x, height)
            x += step
        }
        var y = 0f
        while (y <= height) {
            pattern.moveTo(0f, y)
            pattern.lineTo(width, y)
            y += step
        }
    }

    private fun waves(width: Float, height: Float) {
        var offset = WAVE_FIRST_DP * density
        while (offset < height + width) {
            pattern.moveTo(0f, offset)
            pattern.cubicTo(
                width * 0.35f,
                offset + WAVE_FIRST_PULL_DP * density,
                width * 0.65f,
                offset + WAVE_SECOND_PULL_DP * density,
                width,
                offset + WAVE_END_DP * density
            )
            offset += WAVE_STEP_DP * density
        }
    }
}
