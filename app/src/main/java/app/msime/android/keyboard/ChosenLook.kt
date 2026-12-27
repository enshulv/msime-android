/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import app.msime.android.theme.ThemeManager

private const val TOUCH_ALPHA = 0x0F

internal class ChosenLook private constructor(val text: Int, private val fill: Int, private val touch: Int) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun paint(canvas: Canvas, box: RectF, chosen: Boolean, touched: Boolean, radius: Float, touchRadius: Float) {
        if (!chosen && !touched) return
        paint.color = if (chosen) fill else touch
        val corner = if (chosen) radius else touchRadius
        canvas.drawRoundRect(box, corner, corner, paint)
    }

    companion object {
        fun of(context: Context): ChosenLook? {
            if (ThemeManager.keyboardSkin(context) == null) return null
            val palette = ThemeManager.keyboardPalette(context)
            return ChosenLook(
                palette.activeBackground,
                palette.keyBackground,
                ColorUtils.setAlphaComponent(palette.candidateText, TOUCH_ALPHA)
            )
        }
    }
}
