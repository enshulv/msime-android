/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingKeys
import app.msime.android.testing.FakeContext
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChineseThemesTest {
    private val context = FakeContext()
    private val chinese = listOf("xuanzhi_light", "yangliu_light", "qiugui_light", "dailan_dark")

    private fun palette(id: String): ThemeManager.Palette {
        ThemeManager.setKeyboardTheme(context, id)
        return ThemeManager.keyboardPalette(context)
    }

    private fun luminance(colour: Int): Double {
        fun channel(shift: Int): Double {
            val value = ((colour shr shift) and 0xFF) / 255.0
            return if (value <= 0.03928) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    private fun contrast(first: Int, second: Int): Double {
        val (low, high) = listOf(luminance(first), luminance(second)).sorted()
        return (high + 0.05) / (low + 0.05)
    }

    @Test
    fun theThemeListOffersEveryThemeByTheSameIdAndName() {
        val entry = SettingCatalog.entries.first { it.key == SettingKeys.AndroidKeyboardTheme.KEY }
        val control = entry.control as SettingControl.Choice
        assertEquals(ThemeManager.KEYBOARD_THEME_IDS.toList(), control.values)
        assertTrue(control.values.containsAll(chinese))
    }

    @Test
    fun eachChineseThemeIsItsOwnAndReadable() {
        assertEquals(chinese.size, chinese.map { palette(it).keyboardColor to palette(it).keyBackground }.toSet().size)
        for (id in chinese) {
            val p = palette(id)
            val pairs = listOf(
                "key" to (p.keyText to p.keyBackground),
                "function key" to (p.altKeyText to p.altKeyBackground),
                "accent key" to (p.accentKeyText to p.accentKeyBackground),
                "candidate" to (p.candidateText to p.keyboardColor),
                "comment" to (p.candidateComment to p.keyboardColor),
                "popup" to (p.popupText to p.popupBackground),
                "active" to (p.activeForeground to p.activeBackground)
            )
            for ((name, pair) in pairs) {
                assertTrue("$id $name ${contrast(pair.first, pair.second)}", contrast(pair.first, pair.second) >= 4.5)
            }
        }
    }
}
