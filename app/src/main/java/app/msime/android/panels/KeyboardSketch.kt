/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import app.msime.android.theme.Ui

private const val SIZE_DP = 24f
private const val GAP_SHARE = 0.25f
private const val HEIGHT_SHARE = 0.75f

class KeyboardSketch(context: Context, val keysPerRow: List<Int>) : Drawable() {
    private val size = Ui.dp(context, SIZE_DP)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val height = bounds.height() * HEIGHT_SHARE
        val top = bounds.top + (bounds.height() - height) / 2f
        val row = height / keysPerRow.size
        val cell = bounds.width().toFloat() / keysPerRow.max()
        keysPerRow.forEachIndexed { line, keys ->
            val left = bounds.left + (bounds.width() - cell * keys) / 2f
            repeat(keys) { key ->
                canvas.drawRect(
                    left + cell * key + cell * GAP_SHARE / 2f,
                    top + row * line + row * GAP_SHARE / 2f,
                    left + cell * (key + 1) - cell * GAP_SHARE / 2f,
                    top + row * (line + 1) - row * GAP_SHARE / 2f,
                    paint
                )
            }
        }
    }

    override fun getIntrinsicWidth(): Int = size

    override fun getIntrinsicHeight(): Int = size

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
