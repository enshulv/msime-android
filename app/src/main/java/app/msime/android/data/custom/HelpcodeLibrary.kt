/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

import app.msime.android.settings.helpcodeLines
import app.msime.android.settings.readHelpcodeRows
import java.io.File
import java.io.InputStream

data class TableEntry(val name: String, val displayName: String)

class HelpcodeLibrary(private val files: CustomFiles) {
    fun list(): List<TableEntry> = files.names().map { name ->
        TableEntry(name, files.read(name)?.let(::title) ?: name)
    }

    fun export(name: String): ByteArray? = files.read(name)

    fun exists(name: String): Boolean = files.exists(name)

    fun delete(name: String): Boolean = files.delete(name)

    fun put(name: String, bytes: ByteArray): Boolean = files.write(name, bytes)

    fun adopt(name: String, bytes: ByteArray, write: (File, ByteArray) -> Unit) {
        val target = files.target(name)
        if (!target.exists()) write(target, bytes)
    }

    fun import(fileName: String, input: InputStream, replace: Boolean): Import {
        val name = CustomName.fromFileName(fileName) ?: return Import.BadName
        return readImport(input, MAX_BYTES) { bytes -> store(name, bytes, replace) }
    }

    private fun store(name: String, bytes: ByteArray, replace: Boolean): Import {
        val table = readHelpcodeRows(bytes)
        return when {
            table.characters == 0 -> Import.Rejected(listOf(ImportProblem.NoTableLine(table.skipped)))

            !replace && files.exists(name) -> Import.Exists(name)

            files.write(name, bytes) ->
                Import.Saved(name, ImportDetail.TableStored(table.characters, table.skipped.size))

            else -> Import.Rejected(listOf(ImportProblem.WriteFailed))
        }
    }

    private fun title(bytes: ByteArray): String? {
        val header = helpcodeLines(bytes).takeWhile { it.startsWith("#") }
        return listOf("name", "name_en").firstNotNullOfOrNull { field ->
            val pattern = Regex("#\\s*$field\\s*[:：](.*)")
            header.firstNotNullOfOrNull { pattern.matchEntire(it)?.groupValues?.get(1)?.trim() }
                ?.takeIf { it.isNotEmpty() }
        }
    }

    companion object {
        const val MAX_BYTES = 5 * 1024 * 1024
    }
}
