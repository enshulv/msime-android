/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import app.msime.android.engine.importCodeTable
import java.io.File
import java.io.IOException
import java.io.InputStream

private const val LARGEST_SOURCE = 64L shl 20

enum class TableProblem(val code: Int) {
    NONE(0),
    UNREADABLE(1),
    NOT_UTF8(2),
    TOO_LARGE(3),
    NO_ENTRIES(4),
    NOT_A_CODE_TABLE(5),
    WRITE_FAILED(6)
}

data class TableImport(
    val problem: TableProblem,
    val entries: Int = 0,
    val skipped: Int = 0,
    val badLines: List<Int> = emptyList()
)

private fun reported(report: String): TableImport {
    val fields = report.split('\n')
    return TableImport(
        fields[0].toInt().let { code -> TableProblem.entries.first { it.code == code } },
        fields[1].toInt(),
        fields[2].toInt(),
        fields[3].split(',').mapNotNull(String::toIntOrNull)
    )
}

class WubiTables(private val filesDir: File) {
    fun imported(version: Int): File = File(File(filesDir, WubiTables.FOLDER), fileName(version))

    fun table(version: Int): File {
        val own = imported(version)
        if (own.isFile || version !in shipped) return own
        return File(filesDir, "dict/${fileName(version)}")
    }

    fun available(version: Int): Boolean = table(version).isFile

    fun expected(version: Int): Boolean = version in shipped || imported(version).isFile

    fun import(version: Int, input: InputStream, scratch: File, limit: Long = LARGEST_SOURCE): TableImport {
        val source = File(scratch, SCRATCH_NAME)
        return try {
            scratch.mkdirs()
            val copied = source.outputStream().use { copyAtMost(input, it, limit) }
            if (!copied) return TableImport(TableProblem.TOO_LARGE)
            val target = imported(version)
            target.parentFile?.mkdirs()
            reported(importCodeTable(source, target))
        } catch (e: IOException) {
            TableImport(TableProblem.UNREADABLE)
        } finally {
            source.delete()
        }
    }

    fun delete(version: Int): Boolean = imported(version).delete()

    fun discardPartial() {
        for (version in versions) File(imported(version).path + ".tmp").delete()
    }

    private fun copyAtMost(input: InputStream, output: java.io.OutputStream, limit: Long): Boolean {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return true
            total += count
            if (total > limit) return false
            output.write(buffer, 0, count)
        }
    }

    companion object {
        const val FOLDER = "wubi/custom"
        private const val SCRATCH_NAME = "wubi-import.txt"
        private val NAMES = listOf("wubi86.msd", "wubi98.msd", "wubixsj.msd")

        val versions: IntRange = NAMES.indices

        val shipped: Set<Int> = setOf(0, 1, 2)

        val fileNames: List<String> get() = NAMES

        fun fileName(version: Int): String = NAMES[if (version in NAMES.indices) version else 0]
    }
}
