/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ComposerTest {
    @Test
    fun drainingTakesEverythingTheEngineFinishesInOneCall() {
        var composing = true
        var calls = 0
        val composer = Composer({ composing }) {
            calls++
            composing = false
            "你好v"
        }

        assertEquals("你好v", composer.drain())
        assertEquals(1, calls)
    }

    @Test
    fun anIdleSessionIsNotTouched() {
        val composer = Composer({ false }) { error("finished while idle") }

        assertEquals("", composer.drain())
    }
}
