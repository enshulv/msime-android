/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CursorWatchTest {
    private val watch = CursorWatch()

    @Test
    fun aMoveAfterTheWriteArrivedIsAMoveOnce() {
        watch.wrote(8)
        assertFalse(watch.moved(8, 8))
        assertTrue(watch.moved(2, 2))
        assertFalse(watch.moved(3, 3))
    }

    @Test
    fun lateReportsFromBeforeTheWriteAreNotMoves() {
        watch.wrote(8)
        assertFalse(watch.moved(5, 5))
        watch.wrote(9)
        assertFalse(watch.moved(8, 8))
        assertFalse(watch.moved(9, 9))
        assertTrue(watch.moved(9, 4))
    }

    @Test
    fun aWriteThatLeavesTheArrivedCursorInPlaceStillSeesTheNextMove() {
        watch.wrote(4)
        watch.moved(4, 4)
        watch.wrote(4)
        assertTrue(watch.moved(1, 1))
    }

    @Test
    fun anEditorThatDoesNotReportItsCursorIsNeverAMove() {
        watch.wrote(null)
        assertFalse(watch.moved(2, 2))
    }

    @Test
    fun aSelectionReachingTheWrittenCursorIsNotAMoveElsewhere() {
        watch.wrote(8)
        assertFalse(watch.selects(5, 8))
        watch.moved(8, 8)
        assertTrue(watch.selects(5, 8))
        assertTrue(watch.selects(11, 8))
        assertFalse(watch.selects(2, 4))
        assertFalse(watch.selects(8, 8))
    }
}
