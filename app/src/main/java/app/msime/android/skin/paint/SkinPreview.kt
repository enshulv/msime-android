/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinPhoto
import app.msime.android.skin.opaque

private const val MARGIN_DP = 4f
private const val GAP_DP = 3f
private const val TEXT_SHARE = 0.4f
private const val MOST_PHOTO_SIDE = 1024

class SkinPreview(private val design: SkinDesign, private val density: Float) : Drawable() {
    private class Cap(val label: String, val weight: Float, val function: Boolean = false)

    private val rows = listOf(
        "QWERTY".map { Cap(it.toString(), 1f) },
        "ASDFG".map { Cap(it.toString(), 1f) },
        listOf(Cap("123", 1.4f, function = true), Cap("", 3.2f), Cap("", 1.4f, function = true))
    )
    private val art = KeyArt(design, density)
    private var picture: Bitmap? = null
    private var asked = false
    private val panel = Backdrop(design, density, ::picture)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        color = design.keyForeground.opaque()
        if (design.monospaced) typeface = Typeface.MONOSPACE
    }
    private val cell = RectF()

    fun prepare(width: Int, height: Int) {
        picture = design.photo?.let { SkinPhotos.decode(it, side(width, height)) }
        asked = true
    }

    override fun onBoundsChange(bounds: Rect) {
        panel.bounds = bounds
    }

    override fun draw(canvas: Canvas) {
        panel.draw(canvas)
        val margin = MARGIN_DP * density
        val gap = GAP_DP * density
        val height = (bounds.height() - 2 * margin - (rows.size - 1) * gap) / rows.size
        val width = bounds.width() - 2 * margin
        text.textSize = height * TEXT_SHARE
        var top = bounds.top + margin
        for (row in rows) {
            val unit = (width - (row.size - 1) * gap) / row.sumOf { it.weight.toDouble() }.toFloat()
            var left = bounds.left + margin
            for (cap in row) {
                cell.set(left, top, left + unit * cap.weight, top + height)
                art.draw(canvas, cell, if (cap.function) KeyFace.function(design) else KeyFace.letter(design))
                canvas.drawText(cap.label, cell.centerX(), cell.centerY() - (text.ascent() + text.descent()) / 2f, text)
                left = cell.right + gap
            }
            top += height + gap
        }
    }

    private fun picture(photo: SkinPhoto, ready: () -> Unit): Bitmap? {
        if (!asked) {
            asked = true
            SkinPhotos.load(photo, side(bounds.width(), bounds.height())) {
                picture = it
                ready()
                invalidateSelf()
            }
        }
        return picture
    }

    private fun side(width: Int, height: Int): Int = minOf(maxOf(1, width, height) * 2, MOST_PHOTO_SIDE)

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
