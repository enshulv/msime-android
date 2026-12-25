/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentItemsTest {
    private val context = FakeContext()
    private val recents = RecentItems(context)

    @Test
    fun theNewestItemComesFirstWithoutDuplicates() {
        recents.add("emoji", "a")
        recents.add("emoji", "b")
        recents.add("emoji", "a")
        recents.add("symbol", "c")
        recents.add("symbol", "")
        assertEquals(listOf("a", "b"), recents.list("emoji"))
        assertEquals(listOf("c"), RecentItems(context).list("symbol"))
    }

    @Test
    fun onlyTheLatestFortyEightAreKeptInThePublishedFormat() {
        for (index in 0 until 50) recents.add("emoji", "e$index")
        assertEquals(48, recents.list("emoji").size)
        assertEquals("e49", recents.list("emoji").first())
        assertEquals("e2", recents.list("emoji").last())
        assertEquals(
            recents.list("emoji").joinToString("\u001f"),
            context.preferences("msime_recent").values["emoji"]
        )
    }
}
