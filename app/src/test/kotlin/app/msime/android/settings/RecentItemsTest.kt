/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import app.msime.android.testing.FakeContext
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentItemsTest {
    private val context = FakeContext()
    private val recents = RecentItems(context)

    @Test
    fun theNewestItemComesFirstWithoutDuplicates() {
        recents.add(permit, "emoji", "a")
        recents.add(permit, "emoji", "b")
        recents.add(permit, "emoji", "a")
        recents.add(permit, "symbol", "c")
        recents.add(permit, "symbol", "")
        assertEquals(listOf("a", "b"), recents.list("emoji"))
        assertEquals(listOf("c"), RecentItems(context).list("symbol"))
    }

    @Test
    fun onlyTheLatestFortyEightAreKeptInThePublishedFormat() {
        for (index in 0 until 50) recents.add(permit, "emoji", "e$index")
        assertEquals(48, recents.list("emoji").size)
        assertEquals("e49", recents.list("emoji").first())
        assertEquals("e2", recents.list("emoji").last())
        assertEquals(
            recents.list("emoji").joinToString("\u001f"),
            context.preferences("msime_recent").values["emoji"]
        )
    }
}
