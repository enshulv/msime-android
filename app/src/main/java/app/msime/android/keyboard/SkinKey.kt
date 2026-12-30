/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.skin.SkinDesign
import app.msime.android.skin.opaque
import app.msime.android.skin.paint.KeyFace
import app.msime.android.theme.SkinPalette

internal data class SkinKey(val face: KeyFace, val ink: Int)

internal fun skinKey(design: SkinDesign, key: KeyboardLayouts.Key, shiftLit: Boolean, besideMarks: Boolean): SkinKey {
    val foreground = design.keyForeground.opaque()
    return when {
        key.action == KeyAction.Enter ->
            SkinKey(KeyFace.action(design), SkinPalette.on(design.actionBackground))

        key.action == KeyAction.Shift && shiftLit ->
            SkinKey(KeyFace.letter(design), design.accent.opaque())

        typesText(
            key
        ) || (besideMarks && key.action == KeyAction.Language) -> SkinKey(KeyFace.letter(design), foreground)

        else -> SkinKey(KeyFace.function(design), foreground)
    }
}

private fun typesText(key: KeyboardLayouts.Key): Boolean = when (key.action) {
    KeyAction.Space -> true
    is KeyAction.Punctuation -> true
    else -> !key.function
}
