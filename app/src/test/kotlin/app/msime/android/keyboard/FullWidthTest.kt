/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class FullWidthTest {
    @Test
    fun everyVisibleAsciiCharacterHasOneFullWidthFormAndComesBack() {
        assertEquals('！', fullWidthOf('!'))
        assertEquals('～', fullWidthOf('~'))
        ('!'..'~').forEach { assertEquals(it, halfWidthOf(fullWidthOf(it))) }
        listOf(' ', '。', '中', '\u007f', '\uff00', '\uff5f').forEach {
            assertEquals(it, fullWidthOf(it))
            assertEquals(it, halfWidthOf(it))
        }
    }
}
