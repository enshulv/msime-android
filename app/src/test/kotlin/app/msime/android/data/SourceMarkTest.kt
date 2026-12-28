/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import app.msime.android.engine.SeedStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceMarkTest {
    @Test
    fun marksAlreadyOnDevicesAreSpelledAndReadTheSameWay() {
        assertEquals("pack:community-w1:7", CommunitySource("w1", 7).mark)
        assertEquals("legacy:42", legacySourceMark("42"))
        assertEquals(CommunitySource("w1", 7), CommunitySource.read("pack:community-w1:7"))
        assertEquals(CommunitySource("a:b", 2), CommunitySource.read("pack:community-a:b:2"))
        assertNull(CommunitySource.read("pack:community-w1:next"))
        assertNull(CommunitySource.read("gone-pack:community-w1:7"))
        assertNull(CommunitySource.read("rime"))
        assertTrue(CommunitySource.isOf("pack:community-w1:7", "w1"))
        assertFalse(CommunitySource.isOf("pack:community-w10:7", "w1"))
    }

    @Test
    fun theStatusNumbersOfAnImportReplyStayAsTheyAre() {
        assertEquals(
            listOf("READY", "NOTHING", "CANCELLED", "WRITE_FAILED", "UNREADABLE", "TOO_MANY"),
            SeedStatus.entries.sortedBy { it.code }.map { it.name }
        )
        assertEquals((0..5).toList(), SeedStatus.entries.map { it.code }.sorted())
    }
}
