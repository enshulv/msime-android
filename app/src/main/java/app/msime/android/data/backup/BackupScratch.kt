/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.backup

import java.io.File

class BackupScratch(private val cache: File) {
    val directory = File(cache, "backup")
    val syncDirectory = File(cache, "sync")

    fun importCopy(): File = File.createTempFile(IMPORT_PREFIX, IMPORT_SUFFIX, cache)

    fun clear() {
        remove(directory) { it.isDirectory && it.name.startsWith(STAGING_PREFIX) }
        remove(cache) { it.isFile && IMPORTED.matches(it.name) }
        remove(syncDirectory) { it.isFile && DOWNLOADED.matches(it.name) }
    }

    private fun remove(folder: File, ours: (File) -> Boolean) {
        folder.listFiles().orEmpty().filter(ours).forEach { it.deleteRecursively() }
    }

    companion object {
        const val STAGING_PREFIX = "backup"
        const val SYNC_PREFIX = "sync"
        const val SYNC_SUFFIX = ".part"
        private const val IMPORT_PREFIX = "import"
        private const val IMPORT_SUFFIX = ".zip"
        private val IMPORTED = Regex("$IMPORT_PREFIX-?[0-9]+\\$IMPORT_SUFFIX")
        private val DOWNLOADED = Regex("$SYNC_PREFIX-?[0-9]+\\$SYNC_SUFFIX")
    }
}
