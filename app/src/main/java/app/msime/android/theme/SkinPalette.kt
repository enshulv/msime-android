/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import androidx.core.graphics.ColorUtils
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.opaque

private const val SECONDARY_ALPHA = 0x99
private const val DIVIDER_ALPHA = 0x1F
private const val LIGHT_LUMINANCE = 0.179
private const val STANDS_OUT = 1.2

internal object SkinPalette {
    fun of(design: SkinDesign): ThemeManager.Palette {
        val background = design.background.opaque()
        val key = design.keyBackground.opaque()
        val text = design.keyForeground.opaque()
        val faded = ColorUtils.setAlphaComponent(text, SECONDARY_ALPHA)
        val accent = design.accent.opaque()
        val pressed = if (isLight(design.keyBackground)) 0x1F000000 else 0x33FFFFFF
        return ThemeManager.Palette().apply {
            backgroundColor = background
            barColor = background
            keyboardColor = background
            panelBg = background

            keyBackground = key
            this.key = key
            altKeyBackground = key
            fn = key
            spaceBar = key
            popupBackground = key
            clipboardEntry = key

            keyText = text
            this.text = text
            icon = faded
            candidateText = text
            altKeyText = text
            popupText = text

            candidateLabel = faded
            candidateComment = faded
            hint = faded

            divider = ColorUtils.setAlphaComponent(text, DIVIDER_ALPHA)
            keyBorderColor = divider

            activeBackground = accent
            activeForeground = on(design.accent)
            accentKeyBackground = accent
            accentKeyText = on(design.accent)

            keyPressHighlight = pressed
            keyPressed = ColorUtils.compositeColors(pressed, key)
            fnPressed = keyPressed
        }
    }

    fun selectedTab(design: SkinDesign): Pair<Int, Int> {
        val key = design.keyBackground.opaque()
        val panel = listOfNotNull(design.background, design.gradientEnd)
        val lost = design.photo != null ||
            panel.any { ColorUtils.calculateContrast(key, it.opaque()) < STANDS_OUT }
        return if (lost) design.accent.opaque() to on(design.accent) else key to design.keyForeground.opaque()
    }

    fun on(color: Int): Int = (if (isLight(color)) 0x000000 else 0xFFFFFF).opaque()

    private fun isLight(color: Int): Boolean = ColorUtils.calculateLuminance(color.opaque()) > LIGHT_LUMINANCE
}
