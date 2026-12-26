/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

data class LayoutReport(val displayName: String, val errors: List<String>)

fun interface LayoutCheck {
    fun check(id: String, text: String): LayoutReport
}

data class LayoutEntry(val name: String, val displayName: String, val errors: List<ImportProblem>)

class LayoutLibrary(private val files: CustomFiles, private val check: LayoutCheck) {
    fun list(): List<LayoutEntry> = files.names().map(::entry)

    private fun entry(name: String): LayoutEntry {
        if (files.size(name) > MAX_BYTES) return LayoutEntry(name, name, listOf(ImportProblem.LayoutTooLarge))
        val text = text(name) ?: return LayoutEntry(name, name, listOf(ImportProblem.LayoutUnreadable))
        val report = check.check(ID_PREFIX + name, text)
        return LayoutEntry(name, report.displayName.ifEmpty { name }, report.errors.map(LayoutErrorCode::problem))
    }

    fun text(name: String): String? = files.read(name)?.let(::decode)

    fun export(name: String): ByteArray? = files.read(name)

    fun exists(name: String): Boolean = files.exists(name)

    fun delete(name: String): Boolean = files.delete(name)

    fun import(fileName: String, input: InputStream, replace: Boolean): Import {
        val name = CustomName.fromFileName(fileName) ?: return Import.BadName
        return readImport(input, MAX_BYTES) { bytes -> store(name, bytes, replace) }
    }

    private fun store(name: String, bytes: ByteArray, replace: Boolean): Import {
        val text = decode(bytes) ?: return Import.Unreadable
        val errors = check.check(ID_PREFIX + name, text).errors
        return when {
            errors.isNotEmpty() -> Import.Rejected(errors.map(LayoutErrorCode::problem))
            !replace && files.exists(name) -> Import.Exists(name)
            files.write(name, bytes) -> Import.Saved(name)
            else -> Import.Rejected(listOf(ImportProblem.WriteFailed))
        }
    }

    fun save(name: String, text: String): List<ImportProblem> {
        val bytes = text.toByteArray()
        if (bytes.size > MAX_BYTES) return listOf(ImportProblem.LayoutTooLarge)
        val errors = check.check(ID_PREFIX + name, text).errors
        if (errors.isNotEmpty()) return errors.map(LayoutErrorCode::problem)
        return if (files.write(name, bytes)) emptyList() else listOf(ImportProblem.WriteFailed)
    }

    private fun decode(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        null
    }

    companion object {
        const val ID_PREFIX = "custom/"
        const val MAX_BYTES = 64 * 1024
    }
}
