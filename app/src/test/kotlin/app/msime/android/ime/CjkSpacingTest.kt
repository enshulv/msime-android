/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Test

class CjkSpacingTest {
    @Test
    fun onlyHanNextToHalfWidthLettersOrDigitsGetsASpace() {
        val cases = listOf(
            listOf("中文", "hello", "", " hello"),
            listOf("abc", "你好", "", " 你好"),
            listOf("中", "hello", "国", " hello "),
            listOf("中文，", "hello", "", "hello"),
            listOf("abc ", "你好", "", "你好"),
            listOf("7", "个", "", " 个"),
            listOf("", "你好", "7", "你好 "),
            listOf("中", "ｈｅｌｌｏ", "", "ｈｅｌｌｏ"),
            listOf("abc", "，", "", "，"),
            listOf("abc", "の", "", "の"),
            listOf("abc", "𠀀", "", " 𠀀"),
            listOf("𠀀", "a", "", " a"),
            listOf("abc", "", "中", "")
        )
        for ((before, text, after, expected) in cases) {
            assertEquals("$before|$text|$after", expected, CjkSpacing.pad(text, before, after))
        }
    }

    @Test
    fun textLongerThanTheLimitIsLeftAlone() {
        val long = "中".repeat(1025)
        assertEquals(long, CjkSpacing.pad(long, "a", "b"))
    }
}
