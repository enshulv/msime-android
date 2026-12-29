/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import app.msime.android.theme.ThemeManager

private const val READABLE = 3.0

internal fun chosenInk(palette: ThemeManager.Palette): Int {
    val window = ColorUtils.compositeColors(palette.backgroundColor, Color.BLACK)
    val behind = ColorUtils.compositeColors(palette.barColor, ColorUtils.compositeColors(palette.keyboardColor, window))
    val accent = ColorUtils.compositeColors(palette.accentKeyBackground, behind)
    return if (ColorUtils.calculateContrast(accent, behind) >= READABLE) accent else palette.candidateText
}
