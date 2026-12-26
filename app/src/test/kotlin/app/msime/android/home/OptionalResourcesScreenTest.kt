/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class OptionalResourcesScreenTest {
    @Test
    fun aDictionaryNothingReadsIsNotOfferedForDownloadOrImport() {
        val page = Robolectric.buildActivity(OptionalResourcesActivity::class.java).setup().get()
        val shown = page.screen().toSet()
        val read = listOf(R.string.resource_japanese, R.string.resource_english_phrases)
        val unread = listOf(
            R.string.resource_pack_disciplines,
            R.string.resource_pack_works,
            R.string.resource_pack_places,
            R.string.resource_pack_names
        )

        assertEquals(read.map(page::getString), read.map(page::getString).filter(shown::contains))
        assertEquals(emptyList<String>(), unread.map(page::getString).filter(shown::contains))
    }
}
