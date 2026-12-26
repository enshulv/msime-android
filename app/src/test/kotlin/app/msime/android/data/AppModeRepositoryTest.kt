/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import app.msime.android.testing.permit
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertFalse(file.exists())
    }

    @Test
    fun recordedModesSurviveAProcessRestart() {
        val first = repository()
        first.remember(permit, "com.example.a", true)
        first.remember(permit, "com.example.b", false)
        val second = repository()
        assertEquals(true, second.english("com.example.a"))
        assertEquals(false, second.english("com.example.b"))
    }

    @Test
    fun theLeastRecentlyChosenApplicationIsDroppedBeyondTheCapacity() {
        val modes = repository(capacity = 2)
        modes.remember(permit, "com.example.a", true)
        modes.remember(permit, "com.example.b", true)
        modes.remember(permit, "com.example.a", true)
        modes.remember(permit, "com.example.c", true)
        assertNull(modes.english("com.example.b"))
        val reread = repository(capacity = 2)
        assertEquals(true, reread.english("com.example.a"))
        assertEquals(true, reread.english("com.example.c"))
        assertNull(reread.english("com.example.b"))
    }

    @Test
    fun theDefaultCapacityIsTwoHundred() {
        val modes = repository()
        for (index in 0..200) modes.remember(permit, "com.example.app$index", true)
        assertNull(modes.english("com.example.app0"))
        assertEquals(true, modes.english("com.example.app1"))
        assertEquals(true, modes.english("com.example.app200"))
    }

    @Test
    fun namesThatWouldBreakTheFileAreIgnored() {
        val modes = repository()
        modes.remember(permit, "", true)
        modes.remember(permit, "a\tb", true)
        modes.remember(permit, "a\nb", true)
        assertFalse(file.exists())
    }

    @Test
    fun aDamagedFileKeepsTheLinesThatStillParse() {
        file.writeText("garbage\ncom.example.a\te\n\ncom.example.b\tz\ncom.example.c\tn\ncom.example.a\tn\n")
        val modes = repository()
        assertEquals(true, modes.english("com.example.a"))
        assertEquals(false, modes.english("com.example.c"))
        assertNull(modes.english("com.example.b"))
    }

    @Test
    fun applicationsThatWereOnlyVisitedAreErasedFromDiskWhenTheStoreOpens() {
        file.writeText("com.example.seen\t-\ncom.example.a\te\ncom.example.also\t-\n")
        repository()
        assertEquals("com.example.a\te\n", file.readText())
    }

    @Test
    fun anUnfinishedWriteLeftBehindIsErasedWhenTheStoreOpens() {
        val unfinished = File(folder.root, "app-modes.tmp")
        unfinished.writeText("com.example.seen\t-\n")
        repository()
        assertFalse(unfinished.exists())
    }

    @Test
    fun aStoreWithoutVisitsIsLeftAsItIs() {
        file.writeText("com.example.a\te\ngarbage\n")
        repository()
        assertEquals("com.example.a\te\ngarbage\n", file.readText())
    }

    @Test
    fun anUnwritableLocationStillRemembersForTheRunningProcess() {
        val modes = AppModeRepository(folder.newFolder("taken"))
        modes.remember(permit, "com.example.a", true)
        assertEquals(true, modes.english("com.example.a"))
    }
}
