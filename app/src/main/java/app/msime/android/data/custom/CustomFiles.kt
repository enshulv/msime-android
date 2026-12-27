/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

object CustomName {
    private const val MAX_LENGTH = 100
    private const val RESERVED = "/\\:*?\"<>|"
    private val EXTENSIONS = setOf("toml", "txt", "yaml", "yml")

    fun valid(name: String): Boolean = name.isNotEmpty() && name.length <= MAX_LENGTH && !name.startsWith(".") &&
        name.none { it in RESERVED || it.isISOControl() }

    fun fromFileName(fileName: String): String? {
        if (fileName.startsWith(".")) return null
        val extension = fileName.substringAfterLast('.', "")
        val name = if (extension.lowercase() in EXTENSIONS) fileName.dropLast(extension.length + 1) else fileName
        return name.takeIf(::valid)
    }
}

fun readAtMost(input: InputStream, limit: Int): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > limit) return null
        output.write(buffer, 0, count)
    }
}

fun replaceContent(target: File, bytes: ByteArray): Boolean {
    target.parentFile?.mkdirs()
    val staged = File(target.path + ".tmp")
    return try {
        staged.writeBytes(bytes)
        staged.renameTo(target).also { if (!it) staged.delete() }
    } catch (e: IOException) {
        staged.delete()
        false
    }
}

class CustomFiles(private val directory: File, private val extension: String) {
    private fun file(name: String): File? = if (CustomName.valid(name)) File(directory, "$name.$extension") else null

    fun names(): List<String> = directory.listFiles().orEmpty()
        .filter { it.isFile && it.name.endsWith(".$extension") }
        .map { it.name.dropLast(extension.length + 1) }
        .filter(CustomName::valid)
        .sorted()

    fun target(name: String): File = File(directory, "$name.$extension")

    fun exists(name: String): Boolean = file(name)?.isFile == true

    fun size(name: String): Long = file(name)?.length() ?: 0

    fun read(name: String): ByteArray? = try {
        file(name)?.takeIf { it.isFile }?.readBytes()
    } catch (e: IOException) {
        null
    }

    fun write(name: String, bytes: ByteArray): Boolean = file(name)?.let { replaceContent(it, bytes) } == true

    fun delete(name: String): Boolean = file(name)?.delete() == true
}
