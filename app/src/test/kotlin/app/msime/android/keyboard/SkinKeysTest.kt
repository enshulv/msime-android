/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.skin.PressAnimation
import app.msime.android.skin.SkinDesign
import app.msime.android.skin.paint.KeyFace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SkinKeysTest {
    private val design = SkinDesign(
        keyForeground = 0x111111,
        accent = 0x222222,
        actionBackground = 0xEEEEEE,
        keyOpacity = 0.5
    )
    private val letter = KeyFace.letter(design)
    private val function = KeyFace.function(design)
    private val foreground = 0xFF111111.toInt()

    private fun faceOf(label: String, shifted: Boolean = false): SkinKey {
        val keys = KeyboardLayouts.qwerty().flatten()
        val key = keys.first { it.label == label || it.icon == label }
        return skinKey(design, key, shifted, besideMarks = true)
    }

    @Test
    fun lettersSpaceTheBottomRowMarksAndTheLanguageKeyTakeTheKeyOpacity() {
        listOf("q", "拼音", "，", "。", "globe").forEach {
            assertEquals(it, SkinKey(letter, foreground), faceOf(it))
        }
    }

    @Test
    fun functionKeysAreOpaque() {
        listOf("shift", "delete", "符", "123").forEach {
            assertEquals(it, SkinKey(function, foreground), faceOf(it))
        }
    }

    @Test
    fun aLanguageKeyWithNoMarksBesideItStaysOpaqueLikeTheSymbolKeys() {
        val language = KeyboardLayouts.nineKey().flatten().first { it.action == KeyAction.Language }
        assertEquals(SkinKey(function, foreground), skinKey(design, language, false, besideMarks = false))
    }

    @Test
    fun enterAlwaysTakesTheActionColour() {
        assertEquals(SkinKey(KeyFace.action(design), 0xFF000000.toInt()), faceOf("enter"))
    }

    @Test
    fun aLitShiftShowsTheLetterFaceWithAnAccentArrow() {
        assertEquals(SkinKey(letter, 0xFF222222.toInt()), faceOf("shift", shifted = true))
    }

    private val key = KeyboardLayouts.qwerty()[0][0]
    private val other = KeyboardLayouts.qwerty()[0][1]

    @Test
    fun aPressedKeySinksUntilItIsReleasedThenComesToRest() {
        val motions = KeyMotions()
        motions.press(key, 1000, animated = true)

        assertEquals(0.94f, motions.pose(key, 1100, PressAnimation.NONE).scale, 0.001f)
        assertEquals(1f, motions.pose(other, 1100, PressAnimation.NONE).scale, 0.001f)
        motions.release(key, 2000)
        assertTrue(motions.moving(2100, PressAnimation.NONE))
        assertEquals(1f, motions.pose(key, 2180, PressAnimation.NONE).scale, 0.001f)
        assertTrue(!motions.moving(2180, PressAnimation.NONE))
    }

    @Test
    fun theFlourishRunsForFourHundredMillisecondsPastAQuickTap() {
        val motions = KeyMotions()
        motions.press(key, 0, animated = true)
        motions.release(key, 20)

        assertEquals(1, motions.halos(300, PressAnimation.RIPPLE).size)
        assertTrue(motions.moving(300, PressAnimation.RIPPLE))
        assertEquals(0, motions.halos(400, PressAnimation.RIPPLE).size)
        assertTrue(!motions.moving(400, PressAnimation.RIPPLE))
    }

    @Test
    fun withSystemAnimationsOffAHeldKeyIsOnlyShownPressed() {
        val motions = KeyMotions()
        motions.press(key, 0, animated = false)

        assertEquals(0.94f, motions.pose(key, 0, PressAnimation.BOUNCE).scale, 0.001f)
        assertTrue(!motions.moving(0, PressAnimation.BOUNCE))
        assertEquals(0, motions.halos(100, PressAnimation.GLOW).size)
        motions.release(key, 10)
        assertEquals(1f, motions.pose(key, 10, PressAnimation.BOUNCE).scale, 0.001f)
        assertNull(motions.halos(10, PressAnimation.GLOW).firstOrNull())
    }
}
