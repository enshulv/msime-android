/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.service

import app.msime.android.data.GlyphFilter
import app.msime.android.data.RecentItems
import app.msime.android.engine.enterMode
import app.msime.android.keyboard.KeyAction
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickModeRecentsServiceTest {
    private fun recents() = RecentItems(application) { true }.list()

    @Before
    fun drawEveryGlyph() {
        GlyphFilter.glyphs = { true }
    }

    @After
    fun askTheDeviceAgain() {
        GlyphFilter.glyphs = GlyphFilter.deviceGlyphs
    }

    @Test
    fun aWordStartingWithACapitalCommittedAsTypedIsNotARecentSymbol() {
        val keyboard = ServiceHarness()
        keyboard.type("Sorry")
        keyboard.press(KeyAction.Enter)
        assertEquals(listOf("Sorry"), keyboard.committed)
        assertFalse("Sorry" in recents())
    }

    @Test
    fun aSymbolCommittedByPunctuationWhileComposingIsRecent() {
        val keyboard = ServiceHarness()
        assertTrue(keyboard.engine.enterMode('S'))
        keyboard.type("xl")
        assertEquals("α", keyboard.engine.candidates().first().text)
        keyboard.press(KeyAction.Punctuation(','))
        assertTrue(keyboard.committed.joinToString("").startsWith("α"))
        assertTrue("α" in recents())
    }
}
