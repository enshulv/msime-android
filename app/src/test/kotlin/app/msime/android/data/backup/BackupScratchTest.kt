/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.backup

import app.msime.android.data.AppStartup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = AppStartup::class)
class BackupScratchTest {
    private val application get() = RuntimeEnvironment.getApplication() as AppStartup
    private val cache get() = application.cacheDir

    private fun put(path: String) = File(cache, path).apply {
        parentFile?.mkdirs()
        writeText("x")
    }

    private fun held() = cache.walk().filter { it.isFile }.map { it.relativeTo(cache).invariantSeparatorsPath }.toSet()

    @Test
    fun whatAKilledExportOrRestoreLeftIsGoneAtTheNextStart() {
        put("backup/backup123/export.zip")
        put("backup/backup123/skins/1.json")
        put("import456.zip")
        put("sync/sync789.part")
        put("sync/sync790.part.part")
        put("sync/sync791/model.onnx")
        val others = setOf("backup/notes", "import.txt", "important.zip", "sync/other.part", "keep.zip")
        others.forEach(::put)

        application.onCreate()

        assertEquals(others, held())
    }

    @Test
    fun theNamesUsedForScratchAreTheOnesCleared() {
        val scratch = BackupScratch(cache)
        scratch.importCopy().writeText("x")
        File(scratch.directory, "backup1").apply { mkdirs() }.resolve("export.zip").writeText("x")

        scratch.clear()

        assertEquals(emptySet<String>(), held())
    }
}
