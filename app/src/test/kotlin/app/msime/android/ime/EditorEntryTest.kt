/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.text.InputType
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

class EditorEntryTest {
    private var composition = "nihao"
    private val entry = EditorEntry(LanguageState(SettingsStore(FakeContext()))) { composition = "" }

    @Test
    fun theUnfinishedCompositionDoesNotFollowIntoTheNextEditor() {
        entry.enter(InputType.TYPE_CLASS_TEXT, false)
        assertEquals("", composition)
    }

    @Test
    fun aPasswordFieldNeverReceivesTheUnfinishedComposition() {
        entry.enter(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, false)
        assertEquals("", composition)
    }
}
