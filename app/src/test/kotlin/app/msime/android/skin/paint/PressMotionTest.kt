/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import app.msime.android.skin.PressAnimation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressMotionTest {
    @Test
    fun aHeldKeySinksInSixtyMilliseconds() {
        assertEquals(KeyPose(1f, 0f), PressMotion.press(0, null))
        assertEquals(KeyPose(0.94f, 1f), PressMotion.press(60, null))
        assertEquals(KeyPose(0.94f, 1f), PressMotion.press(5000, null))
    }

    @Test
    fun aReleasedKeyRisesBackInOneHundredAndEightyMilliseconds() {
        val halfway = PressMotion.press(200, 90)

        assertTrue(halfway.scale > 0.94f && halfway.scale < 1f)
        assertEquals(KeyPose(1f, 0f), PressMotion.press(400, 180))
    }

    @Test
    fun aKeyLetGoBeforeItSankRisesFromWhereItWas() {
        assertTrue(PressMotion.press(20, 0).scale > 0.94f)
    }

    @Test
    fun bounceStartsFromTheCurrentScaleAndEndsAtRest() {
        assertEquals(0.9f, PressMotion.flourish(PressAnimation.BOUNCE, 0, 0.9f).scale, 0.001f)
        assertEquals(1f, PressMotion.flourish(PressAnimation.BOUNCE, 400, 0.9f).scale, 0.001f)
        val scales = (0L..400L step 5).map { PressMotion.flourish(PressAnimation.BOUNCE, it, 1f).scale }
        assertEquals(0.86f, scales.min(), 0.01f)
        assertEquals(1.08f, scales.max(), 0.01f)
    }

    @Test
    fun liftRaisesSixDpWhileGrowingAndComesBack() {
        val poses = (0L..400L step 1).map { PressMotion.flourish(PressAnimation.LIFT, it, 1f) }

        assertEquals(-6f, poses.minOf { it.dropDp }, 0.1f)
        assertEquals(1.1f, poses.maxOf { it.scale }, 0.005f)
        assertEquals(KeyPose(1f, 0f), poses.last())
    }

    @Test
    fun rippleAndGlowSpreadOutsideTheKeyAndFade() {
        val ripple = checkNotNull(PressMotion.halo(PressAnimation.RIPPLE, 200))
        val glow = checkNotNull(PressMotion.halo(PressAnimation.GLOW, 0))

        assertEquals(7.5f, ripple.spreadDp, 0.01f)
        assertEquals(0.25f, ripple.alpha, 0.01f)
        assertEquals(false, ripple.filled)
        assertEquals(Halo(0f, 0.35f, true), glow)
        assertNull(PressMotion.halo(PressAnimation.RIPPLE, 400))
        assertNull(PressMotion.halo(PressAnimation.BOUNCE, 100))
    }
}
