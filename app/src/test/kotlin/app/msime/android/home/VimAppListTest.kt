/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VimAppListTest {
    private val settings = SettingsStore(FakeContext())
    private val list = VimAppList(settings)

    private fun stored() = settings.getString("input.vim_mode_apps", "")

    @Test
    fun theListStartsEmptyAndShowsRecentApplicationsUnchecked() {
        assertEquals(listOf("a.one" to false, "b.two" to false), list.rows(listOf("a.one", "b.two")))
    }

    @Test
    fun checkedApplicationsAreStoredAndListedEvenWhenNotRecent() {
        list.set("com.termux", true)
        list.set("org.vim", true)
        list.set("org.vim", true)
        assertEquals("com.termux,org.vim", stored())
        assertEquals(
            listOf("org.vim" to true, "a.one" to false, "com.termux" to true),
            list.rows(listOf("org.vim", "a.one"))
        )
        list.set("com.termux", false)
        assertEquals("org.vim", stored())
    }

    @Test
    fun onlyPackageNamesCanBeTypedIn() {
        assertTrue(list.add("  com.example.app_2 "))
        assertEquals("com.example.app_2", stored())
        for (text in listOf("", "vim", "com.", ".com", "com..a", "com.a,org.b", "com.a b", "1com.a")) {
            assertFalse(text, list.add(text))
        }
        assertEquals("com.example.app_2", stored())
    }
}
