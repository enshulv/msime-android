/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import androidx.core.graphics.ColorUtils
import app.msime.android.skin.BuiltInTheme
import app.msime.android.theme.ThemeManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LanguagePairTest {
    @Test
    fun theOtherLanguageStaysReadableOnEveryTheme() {
        for (theme in BuiltInTheme.entries) {
            val palette = checkNotNull(ThemeManager.builtin(theme.id))
            for ((ink, face) in listOf(palette.keyText to palette.key, palette.altKeyText to palette.fn)) {
                val ground = ColorUtils.compositeColors(face, ColorUtils.setAlphaComponent(palette.keyboardColor, 255))
                val full = ColorUtils.calculateContrast(ColorUtils.compositeColors(ink, ground), ground)
                val faint = ColorUtils.calculateContrast(faintInk(ink, face, palette.keyboardColor), ground)
                assertTrue("${theme.id} $faint of $full", faint >= minOf(3.0, full))
            }
        }
    }
}
