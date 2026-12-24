/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickPhraseLoaderTest {
    private val phrases = mutableListOf<String>()
    private val loader = QuickPhraseLoader(
        { phrases.toTypedArray() },
        { code, text -> phrases.add("$code\t$text") },
        { text -> phrases.removeAll { it.substringAfter('\t') == text } }
    )

    @Test
    fun storedLinesAreAddedAndBrokenOnesSkipped() {
        loader.load("dz\t地址一号\n\nbroken\nyx\ta\tb")
        assertEquals(listOf("dz\t地址一号", "yx\ta\tb"), phrases)
    }
}
