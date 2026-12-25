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

    @Test
    fun loadingAgainMatchesWhatIsStoredNow() {
        loader.load("dz\t地址\nyx\t邮箱")
        loader.load("yx\t邮箱\nsj\t手机")
        assertEquals(listOf("yx\t邮箱", "sj\t手机"), phrases)
        loader.load("")
        assertEquals(emptyList<String>(), phrases)
    }
}
