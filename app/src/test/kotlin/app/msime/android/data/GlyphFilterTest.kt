/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlyphFilterTest {
    private val asked = mutableListOf<String>()

    private fun shown(text: String, vararg missing: String) = GlyphFilter.displayable(text) {
        asked.add(it)
        it !in missing
    }

    @Test
    fun anEmojiSequenceIsAskedForAsOneGlyph() {
        for (emoji in listOf("😀", "👨‍👩‍👧", "👍🏽", "🇨🇳", "❤️", "1️⃣")) {
            asked.clear()
            assertTrue(emoji, shown(emoji))
            assertEquals(listOf(emoji), asked)
            assertFalse(emoji, shown(emoji, emoji))
        }
    }

    @Test
    fun aKaomojiNeedsAGlyphForEveryVisibleCharacter() {
        assertTrue(shown("(>_<)"))
        assertEquals(listOf("(", ">", "_", "<", ")"), asked)
        assertFalse(shown("(＿ω＿)", "ω"))
    }

    @Test
    fun aKaomojiHoldingAnEmojiIsStillCheckedCharacterByCharacter() {
        assertTrue(shown("(^_^)👍", "(^_^)👍"))
        assertFalse(shown("(^_^)👍", "👍"))
    }

    @Test
    fun marksSelectorsAndSpacesAreNotAskedFor() {
        assertTrue(shown("( a\u0301 )\u3000", " ", "\u3000", "\u0301"))
        assertEquals(listOf("(", "a", ")"), asked)
    }

    @Test
    fun aSingleSymbolIsAskedForDirectly() {
        assertTrue(shown("℃"))
        assertFalse(shown("℃", "℃"))
    }

    @Test
    fun nothingVisibleIsNotDisplayable() {
        assertFalse(shown(""))
        assertFalse(shown(" \u3000"))
    }
}
