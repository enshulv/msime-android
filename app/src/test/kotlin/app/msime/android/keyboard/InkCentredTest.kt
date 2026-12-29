/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class InkCentredTest {
    @Test
    fun theOriginPutsTheMiddleOfTheInkOnTheMiddleOfTheKey() {
        val advance = 40f
        val inkAcross = 7f
        val inkDown = -3f
        val (x, y) = InkCentred.origin(inkAcross, inkDown, advance / 2, 100f, 50f)
        assertEquals(100f, x - advance / 2 + inkAcross, 0.001f)
        assertEquals(50f, y + inkDown, 0.001f)
    }

    @Test
    fun onlyFullWidthMarksAreMoved() {
        for (mark in listOf("，", "。", "、", "；", "：", "！", "？", "（", "“", "“”", "……", "，。?!")) {
            assertEquals(mark, true, InkCentred.applies(mark))
        }
        for (label in listOf("a", "拼音", ",", "?!", "123", "")) {
            assertEquals(label, false, InkCentred.applies(label))
        }
    }
}
