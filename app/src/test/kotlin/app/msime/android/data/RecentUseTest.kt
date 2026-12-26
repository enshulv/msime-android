/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import app.msime.android.settings.RecentItems as Stored
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentUseTest {
    private val context = FakeContext()
    private var allowed = true
    private val recents = RecentItems(context) { allowed }

    @Test
    fun theThreeKindsShareOneListNewestFirstWithoutDuplicates() {
        recents.record("😀")
        recents.record("(>_<)")
        recents.record("℃")
        recents.record("😀")
        recents.record("")
        assertEquals(listOf("😀", "℃", "(>_<)"), RecentItems(context) { true }.list())
    }

    @Test
    fun nothingIsRecordedWhileNotAllowed() {
        recents.record("a")
        allowed = false
        recents.record("b")
        assertEquals(listOf("a"), recents.list())
        allowed = true
        recents.record("c")
        assertEquals(listOf("c", "a"), recents.list())
    }

    @Test
    fun theListsKeptBeforeTheUpgradeFollowTheNewEntries() {
        Stored(context).add("symbol", "℃")
        Stored(context).add("emoji", "😀")
        assertEquals(listOf("😀", "℃"), recents.list())
        recents.record("℃")
        assertEquals(listOf("℃", "😀"), recents.list())
    }

    @Test
    fun theCombinedListStopsAtFortyEight() {
        Stored(context).add("emoji", "old")
        for (index in 0 until 50) recents.record("e$index")
        assertEquals(48, recents.list().size)
        assertEquals("e49", recents.list().first())
        assertEquals("e2", recents.list().last())
    }
}
