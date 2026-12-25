/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmartPunctuationTest {
    private val smart = SmartPunctuation()

    @Test
    fun aSpaceRightAfterAChineseCommaRewritesItOnce() {
        smart.onPunctuation(',', "，", "好，", 2)
        assertEquals(",", smart.takeRewrite("好，"))
        assertNull(smart.takeRewrite("好, "))
    }

    @Test
    fun theTextBeforeTheCursorMustStillBeWhatWasCommitted() {
        smart.onPunctuation(',', "，", "好，", 2)
        assertNull(smart.takeRewrite("好的"))
        smart.onPunctuation(',', "，", "好，", 2)
        assertNull(smart.takeRewrite("你，"))
    }

    @Test
    fun lateReportsFromBeforeTheCommitDoNotCancelTheRewrite() {
        smart.onPunctuation(',', "，", "好，", 8)
        smart.onSelectionChanged(5, 5)
        smart.onSelectionChanged(8, 8)
        smart.onSelectionChanged(8, 8)
        assertEquals(",", smart.takeRewrite("好，"))
    }
}
