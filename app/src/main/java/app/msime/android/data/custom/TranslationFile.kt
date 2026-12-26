/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data.custom

import app.msime.android.data.parseTranslations
import java.io.File
import java.io.IOException
import java.io.InputStream

data class TranslationSummary(val entries: Int, val badLines: List<Int>)

class TranslationFile(private val target: File) {
    fun summary(): TranslationSummary? = export()?.let(::parse)

    fun export(): ByteArray? = try {
        target.takeIf { it.isFile }?.readBytes()
    } catch (e: IOException) {
        null
    }

    fun delete(): Boolean = target.delete()

    fun import(input: InputStream, replace: Boolean): Import =
        readImport(input, MAX_BYTES) { bytes -> store(bytes, replace) }

    private fun store(bytes: ByteArray, replace: Boolean): Import {
        val summary = parse(bytes)
        return when {
            summary.entries == 0 -> Import.Rejected(listOf(ImportProblem.NoTranslationLine(summary.badLines)))
            !replace && target.isFile -> Import.Exists("")
            replaceContent(target, bytes) -> Import.Saved("", ImportDetail.TranslationsStored(summary))
            else -> Import.Rejected(listOf(ImportProblem.WriteFailed))
        }
    }

    private fun parse(bytes: ByteArray): TranslationSummary =
        parseTranslations(bytes).let { TranslationSummary(it.words.size, it.badLines) }

    companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
    }
}
