/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipboardSwitchTest {
    private val context = FakeContext()
    private val settings = SettingsStore(context)
    private val switch = ClipboardSwitch(context)

    private fun entries() = ClipboardHistory(context).entries()

    private fun record() = with(ClipboardHistory(context)) {
        add(permit, "置顶的内容")
        setPinned("置顶的内容", true)
        add(permit, "普通内容")
    }

    @Test
    fun switchingOffClearsEverythingIncludingPinnedEntries() {
        switch.set(true)
        record()
        assertEquals(2, switch.entriesLostByDisabling())
        switch.set(false)
        assertFalse(settings.clipboardEnabled())
        assertEquals(emptyList<String>(), entries())
    }

    @Test
    fun historyIsKeptUnlessTheSwitchGoesFromOnToOff() {
        record()
        switch.set(true)
        assertEquals(2, entries().size)
        settings.setBool(SettingKeys.UtilityClipboardHistory.STORAGE, false)
        switch.set(false)
        switch.set(true)
        assertTrue(settings.clipboardEnabled())
        assertEquals(2, entries().size)
    }
}
