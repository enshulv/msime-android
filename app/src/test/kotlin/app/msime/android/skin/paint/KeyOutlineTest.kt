/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin.paint

import app.msime.android.skin.KeyShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyOutlineTest {
    @Test
    fun aRoundedKeyIsInsetOnlyAtTheCorners() {
        val outline = KeyOutline(KeyShape.ROUNDED, 100f, 60f, 10f)

        assertEquals(10f, outline.left(0f), 0.01f)
        assertEquals(90f, outline.right(0f), 0.01f)
        assertEquals(0f, outline.left(10f), 0.01f)
        assertEquals(0f, outline.left(30f), 0.01f)
        assertEquals(10f, outline.left(60f), 0.01f)
    }

    @Test
    fun theRadiusNeverPassesHalfTheShorterSide() {
        val outline = KeyOutline(KeyShape.ROUNDED, 40f, 20f, 20f)

        assertEquals(10f, outline.left(0f), 0.01f)
    }

    @Test
    fun aCapsuleIgnoresTheRadiusAndShrinksToANarrowKey() {
        assertEquals(30f, KeyOutline(KeyShape.CAPSULE, 100f, 60f, 0f).left(0f), 0.01f)
        assertEquals(20f, KeyOutline(KeyShape.CAPSULE, 40f, 60f, 0f).left(0f), 0.01f)
        assertEquals(0f, KeyOutline(KeyShape.CAPSULE, 40f, 60f, 0f).left(30f), 0.01f)
    }

    @Test
    fun aTicketHasSquareCornersAndANotchOnEachSide() {
        val outline = KeyOutline(KeyShape.TICKET, 100f, 50f, 20f)

        assertEquals(0f, outline.left(0f), 0.01f)
        assertEquals(6f, outline.left(25f), 0.01f)
        assertEquals(94f, outline.right(25f), 0.01f)
        assertEquals(0f, outline.left(32f), 0.01f)
    }

    @Test
    fun aPebbleFollowsItsFourCurves() {
        val outline = KeyOutline(KeyShape.PEBBLE, 100f, 100f, 0f)

        assertEquals(35f, outline.left(0f), 0.5f)
        assertEquals(35f, outline.right(0f), 0.5f)
        assertEquals(100f, outline.right(30f), 0.5f)
        assertEquals(0f, outline.left(70f), 0.5f)
        assertEquals(68f, outline.right(100f), 0.5f)
    }

    @Test
    fun aBoxFitsOnlyWhenItStaysInsideByTheMargin() {
        val capsule = KeyOutline(KeyShape.CAPSULE, 100f, 40f, 0f)

        assertTrue(capsule.fits(30f, 10f, 70f, 30f, 2f))
        assertFalse(capsule.fits(2f, 2f, 20f, 18f, 2f))
        assertFalse(capsule.fits(30f, 1f, 70f, 30f, 2f))
    }

    @Test
    fun theRoomForACentredLabelIsTheNarrowestRowItCrosses() {
        val ticket = KeyOutline(KeyShape.TICKET, 100f, 50f, 0f)

        assertEquals(84f, ticket.room(15f, 35f, 2f), 0.01f)
        assertEquals(96f, ticket.room(2f, 10f, 2f), 0.01f)
    }
}
