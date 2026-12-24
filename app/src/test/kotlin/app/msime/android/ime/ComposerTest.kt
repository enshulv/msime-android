/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class ComposerTest {
    private class Session(var pinyin: String, private val words: MutableList<String>) {
        var raws = 0

        fun composer(select: (Session) -> String = { it.takeWord() }) = Composer(
            { pinyin.isNotEmpty() },
            { pinyin },
            { select(this) },
            {
                raws++
                pinyin.also { pinyin = "" }
            }
        )

        fun takeWord(): String {
            val word = words.removeAt(0)
            pinyin = if (words.isEmpty()) "" else pinyin.drop(2)
            return word
        }
    }

    @Test
    fun drainingSelectsUntilNothingIsLeftComposing() {
        val session = Session("nihao", mutableListOf("你", "好"))
        assertEquals("你好", session.composer().drain())
        assertEquals("", session.pinyin)
        assertEquals(0, session.raws)
    }
}
