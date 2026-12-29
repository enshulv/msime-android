/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import app.msime.android.skin.SkinDesign

data class KeyFace(val color: Int, val opacity: Float) {
    companion object {
        fun letter(design: SkinDesign) = KeyFace(design.keyBackground, design.keyOpacity.toFloat())

        fun function(design: SkinDesign) = KeyFace(design.keyBackground, 1f)

        fun action(design: SkinDesign) = KeyFace(design.actionBackground, 1f)
    }
}
