/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CandidateStyleSettingsTest {
    private val context = FakeContext()
    private val settings = CandidateStyleSettings(SettingsStore(context))
    private val values get() = context.preferences("msime_settings").values

    @Test
    fun nothingStoredKeepsTheShippedStrip() {
        assertEquals(20, settings.fontSizeSp())
        assertNull(settings.textColor())
        assertNull(settings.firstTextColor())
        assertFalse(settings.firstBackground())
        assertTrue(settings.swipePaging())
    }

    @Test
    fun coloursAreSixHexDigitsAndOpaque() {
        values["appearance.cand_text_color"] = "#102030"
        values["appearance.first_candidate_text_color"] = "#zz0000"
        assertEquals(0xFF102030.toInt(), settings.textColor())
        assertNull(settings.firstTextColor())
    }

    @Test
    fun fontSizeIsClampedAndWrongTypesReadAsDefaults() {
        values["appearance.font_size"] = 99
        values["android.candidate_swipe_paging"] = "no"
        assertEquals(28, settings.fontSizeSp())
        assertTrue(settings.swipePaging())
    }
}
