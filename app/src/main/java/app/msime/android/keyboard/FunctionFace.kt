/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import app.msime.android.theme.ThemeManager

private const val LEAST_CONTRAST = 1.25
private const val LEGIBLE_CONTRAST = 3.0
private const val STEPS = 100

internal object FunctionFace {
    fun of(face: Int, palette: ThemeManager.Palette): Int {
        val behind = behind(palette)
        return (0..STEPS).asSequence()
            .map { ColorUtils.blendARGB(face, palette.keyText, it.toFloat() / STEPS) }
            .firstOrNull { contrast(it, behind) >= LEAST_CONTRAST } ?: face
    }

    fun ink(face: Int, palette: ThemeManager.Palette): Int {
        val under = ColorUtils.compositeColors(face, behind(palette))
        return if (contrast(palette.altKeyText, under) >= LEGIBLE_CONTRAST) palette.altKeyText else palette.keyText
    }

    private fun behind(palette: ThemeManager.Palette): Int {
        val window = ColorUtils.compositeColors(palette.backgroundColor, Color.BLACK)
        return ColorUtils.compositeColors(palette.keyboardColor, window)
    }

    private fun contrast(colour: Int, under: Int) =
        ColorUtils.calculateContrast(ColorUtils.compositeColors(colour, under), under)
}
