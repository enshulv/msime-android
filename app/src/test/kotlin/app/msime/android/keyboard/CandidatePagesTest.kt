/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CandidatePagesTest {
    @Test
    fun pagesOfDifferentLengthsFollowEachOther() {
        val lengths = intArrayOf(2, 3, 1, 4)
        val pages = CandidatePages(9) { _, page -> lengths[page] }
        assertEquals(listOf(0, 2, 5, 6), (0..3).map(pages::start))
        assertNull(pages.start(4))
        assertEquals(4, pages.count)
        assertEquals(listOf(0, 0, 1, 1, 1, 2, 3, 3, 3), (0..8).map(pages::pageOf))
        assertEquals(listOf(2, 5, 6, 9), (0..3).map(pages::end))
    }

    @Test
    fun anEmptyListHasNoPageAndNoSelection() {
        val pages = CandidatePages.uniform(0, 6)
        assertEquals(null, pages.start(0))
        assertEquals(0, pages.count)
        assertEquals(null, pages.selected(0))
    }
}
