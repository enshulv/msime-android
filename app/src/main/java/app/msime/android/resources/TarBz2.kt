/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.resources

import java.io.File
import java.io.InputStream
import java.util.zip.ZipException

private const val HEADER = 512
private const val NAME_LENGTH = 100
private const val SIZE_AT = 124
private const val SIZE_LENGTH = 12
private const val CHECKSUM_AT = 148
private const val CHECKSUM_LENGTH = 8
private const val TYPE_AT = 156
private const val MAGIC_AT = 257
private const val PREFIX_AT = 345
private const val PREFIX_LENGTH = 155
private const val LONGEST_METADATA = 64 * 1024

private fun corrupt(what: String): Nothing = throw ZipException("tar: $what")

private class Entry(val name: String, val size: Long, val type: Char)

private class Budget(private val input: InputStream, private var left: Long) {
    val exhausted get() = left < 0

    fun read(into: ByteArray, length: Int): Int {
        val count = input.read(into, 0, length)
        if (count > 0) left -= count
        return count
    }

    fun fill(into: ByteArray, length: Int) {
        var at = 0
        while (at < length) {
            val count = input.read(into, at, length - at)
            if (count < 0) corrupt("truncated")
            at += count
        }
        left -= length
    }
}

fun extractTarBz2(
    archive: InputStream,
    into: File,
    fileLimit: Long,
    totalLimit: Long,
    checkpoint: () -> Unit = {},
    nameFor: (entryName: String) -> String?
): Boolean = Bzip2InputStream(archive).use { inflated ->
    val tar = Budget(inflated, totalLimit)
    val buffer = ByteArray(64 * 1024)
    var longName: String? = null
    while (true) {
        checkpoint()
        val entry = readHeader(tar, buffer) ?: break
        if (entry.type == 'L' || entry.type == 'x') {
            val text = readMetadata(tar, buffer, entry.size)
            longName = if (entry.type == 'L') text.substringBefore('\u0000') else paxPath(text) ?: longName
            continue
        }
        val name = longName ?: entry.name
        longName = null
        val regular = entry.type == '0' || entry.type == '\u0000'
        val wanted = if (regular) nameFor(name) else null
        val target = wanted?.let { plainFile(into, it) }?.takeUnless { it.exists() }
        if (target != null && entry.size > fileLimit) return@use false
        if (!copyBody(tar, buffer, entry.size, target, checkpoint)) return@use false
    }
    while (tar.read(buffer, buffer.size) >= 0) {
        checkpoint()
        if (tar.exhausted) return@use false
    }
    true
}

private fun plainFile(into: File, name: String): File {
    if (name != File(name).name || name == "." || name == "..") corrupt("target name is a path")
    return File(into, name)
}

private fun copyBody(tar: Budget, buffer: ByteArray, size: Long, target: File?, checkpoint: () -> Unit): Boolean {
    var left = size
    val padding = (HEADER - size % HEADER) % HEADER
    target?.outputStream().use { output ->
        while (left > 0) {
            checkpoint()
            val step = minOf(left, buffer.size.toLong()).toInt()
            tar.fill(buffer, step)
            if (tar.exhausted) return false
            output?.write(buffer, 0, step)
            left -= step
        }
    }
    if (padding > 0) tar.fill(buffer, padding.toInt())
    return !tar.exhausted
}

private fun readMetadata(tar: Budget, buffer: ByteArray, size: Long): String {
    if (size > LONGEST_METADATA) corrupt("metadata too long")
    val padded = ((size + HEADER - 1) / HEADER * HEADER).toInt()
    val bytes = ByteArray(padded)
    var at = 0
    while (at < padded) {
        val step = minOf(padded - at, buffer.size)
        tar.fill(buffer, step)
        buffer.copyInto(bytes, at, 0, step)
        at += step
    }
    return String(bytes, 0, size.toInt(), Charsets.UTF_8)
}

private fun paxPath(records: String): String? = records.split('\n')
    .map { it.substringAfter(' ', "") }
    .lastOrNull { it.startsWith("path=") }
    ?.removePrefix("path=")

private fun readHeader(tar: Budget, buffer: ByteArray): Entry? {
    tar.fill(buffer, HEADER)
    if ((0 until HEADER).all { buffer[it] == 0.toByte() }) return null
    val sum = (0 until HEADER).sumOf {
        if (it in CHECKSUM_AT until CHECKSUM_AT + CHECKSUM_LENGTH) ' '.code else buffer[it].toInt() and 0xFF
    }
    if (octal(buffer, CHECKSUM_AT, CHECKSUM_LENGTH) != sum.toLong()) corrupt("header checksum mismatch")
    val name = field(buffer, 0, NAME_LENGTH)
    val prefix = if (field(buffer, MAGIC_AT, 6) == "ustar") field(buffer, PREFIX_AT, PREFIX_LENGTH) else ""
    return Entry(
        if (prefix.isEmpty()) name else "$prefix/$name",
        octal(buffer, SIZE_AT, SIZE_LENGTH),
        (buffer[TYPE_AT].toInt() and 0xFF).toChar()
    )
}

private fun field(buffer: ByteArray, at: Int, length: Int): String {
    var end = at
    while (end < at + length && buffer[end] != 0.toByte()) end++
    return String(buffer, at, end - at, Charsets.UTF_8)
}

private fun octal(buffer: ByteArray, at: Int, length: Int): Long {
    val digits = field(buffer, at, length).trim()
    return digits.toLongOrNull(8)?.takeIf { it >= 0 } ?: corrupt("bad number")
}
