/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.theme

import app.msime.android.skin.SkinDesign
import app.msime.android.skin.SkinPhoto
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkinPaletteTest {
    private val design = SkinDesign(
        background = 0x101010,
        keyBackground = 0xF0F0F0,
        keyForeground = 0x202020,
        accent = 0x336699,
        actionBackground = 0xEEEE00,
        keyOpacity = 0.5
    )
    private val palette = SkinPalette.of(design)

    private fun all(vararg colors: Int) = colors.toList()

    @Test
    fun panelsAndTheCandidateBarTakeTheBackground() {
        assertEquals(
            List(4) { 0xFF101010.toInt() },
            all(palette.backgroundColor, palette.barColor, palette.keyboardColor, palette.panelBg)
        )
    }

    @Test
    fun keysAndCardsAreOpaqueKeyBackgroundWithTheForegroundOnThem() {
        assertEquals(
            List(6) { 0xFFF0F0F0.toInt() },
            all(
                palette.keyBackground,
                palette.altKeyBackground,
                palette.fn,
                palette.spaceBar,
                palette.popupBackground,
                palette.clipboardEntry
            )
        )
        assertEquals(
            List(4) { 0xFF202020.toInt() },
            all(palette.keyText, palette.candidateText, palette.popupText, palette.altKeyText)
        )
    }

    @Test
    fun secondaryTextAndDividersAreFadedForeground() {
        assertEquals(
            List(4) { 0x99202020.toInt() },
            all(palette.candidateLabel, palette.candidateComment, palette.hint, palette.icon)
        )
        assertEquals(List(2) { 0x1F202020 }, all(palette.divider, palette.keyBorderColor))
    }

    @Test
    fun theAccentCarriesWhicheverOfBlackOrWhiteReadsOnIt() {
        assertEquals(0xFF336699.toInt(), palette.activeBackground)
        assertEquals(0xFFFFFFFF.toInt(), palette.activeForeground)
        assertEquals(0xFF000000.toInt(), SkinPalette.of(design.copy(accent = 0xAACCEE)).activeForeground)
        assertEquals(0xFF000000.toInt(), SkinPalette.on(0xEEEE00))
        assertEquals(0xFFFFFFFF.toInt(), SkinPalette.on(0x333333))
    }

    @Test
    fun theSelectedTabTakesTheKeyColourWhereItStandsOutFromThePanel() {
        assertEquals(0xFFF0F0F0.toInt() to 0xFF202020.toInt(), SkinPalette.selectedTab(design))
    }

    @Test
    fun theSelectedTabTakesTheAccentWhereTheKeyColourIsLostInThePanel() {
        val lost = listOf(
            design.copy(background = 0xEEEEEE),
            design.copy(gradientEnd = 0xEEEEEE),
            design.copy(photo = SkinPhoto(byteArrayOf(1)))
        )

        assertEquals(
            List(3) { 0xFF336699.toInt() to 0xFFFFFFFF.toInt() },
            lost.map(SkinPalette::selectedTab)
        )
    }
}
