/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.core

import app.msime.android.data.QuickPhraseLoader
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ServiceShutdownTest {
    @Test
    fun quickPhrasesArrivingAfterTheEngineIsClosedStayStored() {
        val engine = MsimeEngine()
        engine.close()
        var stored: String? = "dz\t地址"

        QuickPhraseLoader({ stored }, engine::importQuickPhrases, { stored = null }).load()

        assertEquals("dz\t地址", stored)
    }
}
