/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import androidx.core.graphics.ColorUtils
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.opaque

private const val LIGHT_LUMINANCE = 0.179

internal fun isLightColour(color: Int): Boolean = ColorUtils.calculateLuminance(color.opaque()) > LIGHT_LUMINANCE

internal fun pressShade(face: Int): Int = if (isLightColour(face)) 0x1F000000 else 0x33FFFFFF

data class KeyFace(val color: Int, val opacity: Float) {
    fun held() = KeyFace(
        ColorUtils.compositeColors(pressShade(color), color.opaque()),
        maxOf(opacity, HELD_OPACITY)
    )

    companion object {
        private const val HELD_OPACITY = 0.35f

        fun letter(design: SkinDesign) = KeyFace(design.keyBackground, design.keyOpacity.toFloat())

        fun function(design: SkinDesign) = KeyFace(design.keyBackground, 1f)

        fun action(design: SkinDesign) = KeyFace(design.actionBackground, 1f)
    }
}
