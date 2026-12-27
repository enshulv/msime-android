/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

import java.io.InputStream

data class TableEntry(val name: String, val displayName: String)

private class TableText(val characters: Int, val skipped: List<Int>)

class HelpcodeLibrary(private val files: CustomFiles) {
    fun list(): List<TableEntry> = files.names().map { name ->
        TableEntry(name, files.read(name)?.let(::title) ?: name)
    }

    fun export(name: String): ByteArray? = files.read(name)

    fun exists(name: String): Boolean = files.exists(name)

    fun delete(name: String): Boolean = files.delete(name)

    fun import(fileName: String, input: InputStream, replace: Boolean): Import {
        val name = CustomName.fromFileName(fileName) ?: return Import.BadName
        return readImport(input, MAX_BYTES) { bytes -> store(name, bytes, replace) }
    }

    private fun store(name: String, bytes: ByteArray, replace: Boolean): Import {
        val table = parse(bytes)
        return when {
            table.characters == 0 -> Import.Rejected(listOf(ImportProblem.NoTableLine(table.skipped)))

            !replace && files.exists(name) -> Import.Exists(name)

            files.write(name, bytes) ->
                Import.Saved(name, ImportDetail.TableStored(table.characters, table.skipped.size))

            else -> Import.Rejected(listOf(ImportProblem.WriteFailed))
        }
    }

    private fun lines(bytes: ByteArray): List<String> =
        String(bytes, Charsets.UTF_8).removePrefix("\uFEFF").split('\n').map { it.removeSuffix("\r") }

    private fun parse(bytes: ByteArray): TableText {
        val characters = HashSet<String>()
        val skipped = ArrayList<Int>()
        lines(bytes).forEachIndexed { index, line ->
            if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
            val character = line.substringBefore('=', "")
            val code = line.substringAfter('=', "").take(CODE_LENGTH)
            val single = character.isNotEmpty() && character.codePointCount(0, character.length) == 1 &&
                '\uFFFD' !in character
            if (single && code.isNotEmpty() && code.all { it in 'a'..'z' }) {
                characters.add(character)
            } else {
                skipped.add(index + 1)
            }
        }
        return TableText(characters.size, skipped)
    }

    private fun title(bytes: ByteArray): String? {
        val header = lines(bytes).takeWhile { it.startsWith("#") }
        return listOf("name", "name_en").firstNotNullOfOrNull { field ->
            val pattern = Regex("#\\s*$field\\s*[:：](.*)")
            header.firstNotNullOfOrNull { pattern.matchEntire(it)?.groupValues?.get(1)?.trim() }
                ?.takeIf { it.isNotEmpty() }
        }
    }

    companion object {
        const val MAX_BYTES = 5 * 1024 * 1024
        private const val CODE_LENGTH = 2
    }
}
