/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.text.InputType
import app.msime.android.privacy.PrivacyGate
import app.msime.android.settings.RecentItems as Stored
import app.msime.android.testing.FakeContext
import app.msime.android.testing.permit
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentUseTest {
    private val context = FakeContext()
    private val gate = PrivacyGate()
    private val kept = checkNotNull(gate.permit())
    private var allowed = true
        set(value) {
            field = value
            val variation = if (value) InputType.TYPE_TEXT_VARIATION_NORMAL else InputType.TYPE_TEXT_VARIATION_PASSWORD
            gate.onEditor(InputType.TYPE_CLASS_TEXT or variation, 0)
        }
    private val recents = RecentItems(context)

    private fun record(text: String) {
        recents.record(kept, text)
    }

    @Test
    fun theThreeKindsShareOneListNewestFirstWithoutDuplicates() {
        record("😀")
        record("(>_<)")
        record("℃")
        record("😀")
        record("")
        assertEquals(listOf("😀", "℃", "(>_<)"), RecentItems(context).list())
    }

    @Test
    fun nothingIsRecordedWhileNotAllowed() {
        record("a")
        allowed = false
        record("b")
        assertEquals(listOf("a"), recents.list())
        allowed = true
        record("c")
        assertEquals(listOf("c", "a"), recents.list())
    }

    @Test
    fun theListsKeptBeforeTheUpgradeFollowTheNewEntries() {
        Stored(context).add(permit, "symbol", "℃")
        Stored(context).add(permit, "emoji", "😀")
        assertEquals(listOf("😀", "℃"), recents.list())
        record("℃")
        assertEquals(listOf("℃", "😀"), recents.list())
    }

    @Test
    fun theCombinedListStopsAtFortyEight() {
        Stored(context).add(permit, "emoji", "old")
        for (index in 0 until 50) record("e$index")
        assertEquals(48, recents.list().size)
        assertEquals("e49", recents.list().first())
        assertEquals("e2", recents.list().last())
    }
}
