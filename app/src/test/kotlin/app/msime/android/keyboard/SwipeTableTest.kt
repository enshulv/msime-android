/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import app.msime.android.core.MsimeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SwipeTableTest {
    private val table = SwipeTable(mapOf("a" to ";", "q" to "", "d" to "\$", "f" to "——", "g" to " "))

    private fun swipe(letter: String, factory: String, chinese: Boolean = true, fullWidth: Boolean = false) =
        table.output(letter, factory, chinese, fullWidth)

    @Test
    fun aCustomMarkGoesThroughChinesePunctuation() {
        assertEquals(SwipeOutput.Punctuation(';'), swipe("a", "@"))
        assertEquals(SwipeOutput.Literal(";"), swipe("a", "@", chinese = false))
        assertEquals(SwipeOutput.Literal("；"), swipe("a", "@", chinese = false, fullWidth = true))
    }

    @Test
    fun otherCustomCharactersAreLiteral() {
        assertEquals(SwipeOutput.Literal("\$"), swipe("d", "\$"))
        assertEquals(SwipeOutput.Literal("＄"), swipe("d", "\$", fullWidth = true))
    }

    @Test
    fun emptyTypesNothingAndShowsNothing() {
        assertEquals(SwipeOutput.Nothing, swipe("q", "1"))
        assertEquals("", table.face("q", "1", true))
    }

    @Test
    fun untouchedKeysFollowTheSameRulesAsCustomOnes() {
        assertEquals(SwipeOutput.Punctuation('?'), swipe("m", "?"))
        assertEquals("？", table.face("m", "?", true))
        assertEquals(SwipeOutput.Literal("?"), swipe("m", "?", chinese = false))
        assertEquals(SwipeOutput.Literal("？"), swipe("m", "?", chinese = false, fullWidth = true))
        assertEquals("?", table.face("m", "?", false))
        assertEquals(SwipeOutput.Literal("＃"), swipe("s", "#", fullWidth = true))
        assertEquals("#", table.face("s", "#", true))
    }

    @Test
    fun entriesThatAreNotOneVisibleCharacterAreIgnored() {
        assertEquals(SwipeOutput.Literal("-"), swipe("f", "-"))
        assertEquals(SwipeOutput.Literal("&"), swipe("g", "&"))
        assertFalse(SwipeTable.accepts(""))
        assertFalse(SwipeTable.accepts("\u3000"))
        assertFalse(SwipeTable.accepts("ab"))
        assertTrue(SwipeTable.accepts("😀"))
    }

    @Test
    fun editingSetsClearsAndRestoresOneKey() {
        val edited = table.with("s", "?").with("a", null).with("q", "")
        assertEquals(mapOf("s" to "?", "q" to "", "d" to "\$"), edited.entries)
    }

    @Test
    fun theKeyFaceShowsTheMarkTheEngineTypes() {
        MsimeEngine().use { engine ->
            ",.?!;:\"'\\()[]<>".forEach { ascii ->
                val face = SwipeTable(mapOf("a" to ascii.toString())).face("a", "@", true)
                assertEquals("face of $ascii", engine.punctuation(ascii), face)
                if (ascii == '"' || ascii == '\'' || ascii == '<') engine.punctuation(if (ascii == '<') '>' else ascii)
            }
        }
    }
}
