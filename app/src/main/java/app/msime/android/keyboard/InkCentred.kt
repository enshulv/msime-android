/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect

object InkCentred {
    private const val FULL_WIDTH = "，。、；：？！（）【】《》〈〉「」『』“”‘’〔〕｛｝…—～·￥"
    private const val BESIDE_THEM = ",.;:?!()"

    fun applies(label: String): Boolean =
        label.any { it in FULL_WIDTH } && label.all { it in FULL_WIDTH || it in BESIDE_THEM }

    fun place(paint: Paint, label: String, centreX: Float, centreY: Float): PointF {
        val ink = Rect()
        paint.getTextBounds(label, 0, label.length, ink)
        val anchor = when (paint.textAlign) {
            Paint.Align.LEFT -> 0f
            Paint.Align.CENTER -> paint.measureText(label) / 2f
            else -> paint.measureText(label)
        }
        val (x, y) = origin(ink.exactCenterX(), ink.exactCenterY(), anchor, centreX, centreY)
        return PointF(x, y)
    }

    fun origin(inkAcross: Float, inkDown: Float, anchor: Float, centreX: Float, centreY: Float): Pair<Float, Float> =
        centreX + anchor - inkAcross to centreY - inkDown
}
