/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.keyboard.KeyAction
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BareLetterServiceTest {
    @Test
    fun spaceAfterASingleUCommitsTheLetter() {
        val keyboard = ServiceHarness()
        keyboard.type("u")
        keyboard.press(KeyAction.Space)
        assertEquals(listOf("u"), keyboard.committed)
    }
}
