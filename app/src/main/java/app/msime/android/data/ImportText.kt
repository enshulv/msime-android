/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

const val MAX_IMPORT_BYTES = 64L shl 20

sealed interface ImportText {
    data class Read(val text: String) : ImportText

    data object Empty : ImportText

    data object TooLarge : ImportText
}

private val byteOrderMarks = listOf(
    byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) to Charsets.UTF_8,
    byteArrayOf(0xFF.toByte(), 0xFE.toByte()) to Charsets.UTF_16LE,
    byteArrayOf(0xFE.toByte(), 0xFF.toByte()) to Charsets.UTF_16BE
)

fun readImportText(input: InputStream, limit: Long = MAX_IMPORT_BYTES): ImportText {
    val bytes = readWithin(input, limit) ?: return ImportText.TooLarge
    val text = decode(bytes)
    return if (text.isEmpty()) ImportText.Empty else ImportText.Read(text)
}

private fun readWithin(input: InputStream, limit: Long): ByteArray? {
    val collected = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = input.read(buffer)
        if (count == -1) return collected.toByteArray()
        if (collected.size() + count > limit) return null
        collected.write(buffer, 0, count)
    }
}

private fun decode(bytes: ByteArray): String {
    val marked = byteOrderMarks.firstOrNull { (mark, _) ->
        bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it] }
    }
    if (marked != null) {
        val (mark, charset) = marked
        return String(bytes, mark.size, bytes.size - mark.size, charset)
    }
    return try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        String(bytes, Charset.forName("GB18030"))
    }
}
