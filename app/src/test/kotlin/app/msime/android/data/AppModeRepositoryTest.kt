/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppModeRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file: File
        get() = File(folder.root, "app-modes")

    private fun repository(capacity: Int = AppModeRepository.CAPACITY) = AppModeRepository(file, capacity)

    @Test
    fun anUnknownApplicationHasNoRecordedMode() {
        assertNull(repository().english("com.example.a"))
        assertEquals(emptyList<String>(), repository().recent())
    }

    @Test
    fun recordedModesSurviveAProcessRestart() {
        val first = repository()
        first.remember("com.example.a", true)
        first.remember("com.example.b", false)
        val second = repository()
        assertEquals(true, second.english("com.example.a"))
        assertEquals(false, second.english("com.example.b"))
        assertEquals(listOf("com.example.b", "com.example.a"), second.recent())
    }

    @Test
    fun touchingAnApplicationListsItWithoutRecordingAMode() {
        val modes = repository()
        modes.remember("com.example.a", true)
        modes.touch("com.example.b")
        modes.touch("com.example.a")
        assertNull(modes.english("com.example.b"))
        assertEquals(true, modes.english("com.example.a"))
        assertEquals(listOf("com.example.a", "com.example.b"), repository().recent())
    }

    @Test
    fun theLeastRecentlyUsedApplicationIsDroppedBeyondTheCapacity() {
        val modes = repository(capacity = 2)
        modes.remember("com.example.a", true)
        modes.remember("com.example.b", true)
        modes.touch("com.example.a")
        modes.remember("com.example.c", true)
        assertEquals(listOf("com.example.c", "com.example.a"), modes.recent())
        assertNull(modes.english("com.example.b"))
        assertEquals(listOf("com.example.c", "com.example.a"), repository(capacity = 2).recent())
    }

    @Test
    fun namesThatWouldBreakTheFileAreIgnored() {
        val modes = repository()
        modes.remember("", true)
        modes.remember("a\tb", true)
        modes.touch("a\nb")
        assertEquals(emptyList<String>(), repository().recent())
    }

    @Test
    fun aDamagedFileKeepsTheLinesThatStillParse() {
        file.writeText("garbage\ncom.example.a\te\n\ncom.example.b\tz\ncom.example.c\tn\ncom.example.a\tn\n")
        val modes = repository()
        assertEquals(listOf("com.example.a", "com.example.c"), modes.recent())
        assertEquals(true, modes.english("com.example.a"))
    }

    @Test
    fun anUnwritableLocationStillRemembersForTheRunningProcess() {
        val modes = AppModeRepository(folder.newFolder("taken"))
        modes.remember("com.example.a", true)
        assertEquals(true, modes.english("com.example.a"))
    }
}
