/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.engine

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TraditionalTextTest {
    @Test
    fun convertsByRegionWhateverTheCharacterSetSettingSays() {
        val taiwan = loadTraditionalText("src/main/assets/opencc", "TW")
        val hongKong = loadTraditionalText("src/main/assets/opencc", "HK")
        assertEquals("裡面的頭髮", taiwan("里面的头发"))
        assertEquals("裏面", hongKong("里面"))
    }
}
