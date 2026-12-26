/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.data

import android.content.Context
import app.msime.android.privacy.RecordPermit
import java.io.File
import java.io.IOException

class AppModeRepository(private val file: File, private val capacity: Int = CAPACITY) {
    private val pending = File(file.path + ".tmp")
    private val entries: MutableList<Entry> = load()

    fun english(app: String): Boolean? = entries.firstOrNull { it.app == app }?.english

    fun remember(permit: RecordPermit, app: String, english: Boolean) {
        if (permit.current) place(Entry(app, english))
    }

    private fun place(entry: Entry) {
        if (!isStorable(entry.app) || entries.firstOrNull() == entry) return
        entries.removeAll { it.app == entry.app }
        entries.add(0, entry)
        while (entries.size > capacity) entries.removeAt(entries.lastIndex)
        save(entries)
    }

    private fun load(): MutableList<Entry> {
        pending.delete()
        val text = try {
            file.readText()
        } catch (ignored: IOException) {
            ""
        }
        val kept = text.lineSequence()
            .mapNotNull(::parse)
            .distinctBy { it.app }
            .take(capacity)
            .toMutableList()
        if (text.lineSequence().any(::isVisitOnly)) save(kept)
        return kept
    }

    private fun isVisitOnly(line: String) = line.endsWith("\t$VISIT_ONLY")

    private fun parse(line: String): Entry? {
        val parts = line.split('\t')
        if (parts.size != 2 || !isStorable(parts[0])) return null
        return when (parts[1]) {
            ENGLISH -> Entry(parts[0], true)
            NATIVE -> Entry(parts[0], false)
            else -> null
        }
    }

    private fun save(entries: List<Entry>) {
        val text = entries.joinToString("") { "${it.app}\t${code(it.english)}\n" }
        try {
            pending.writeText(text)
            if (!pending.renameTo(file)) pending.delete()
        } catch (ignored: IOException) {
        }
    }

    private fun code(english: Boolean) = if (english) ENGLISH else NATIVE

    private fun isStorable(app: String) = app.isNotEmpty() && app.none { it == '\t' || it == '\n' || it == '\r' }

    private data class Entry(val app: String, val english: Boolean)

    companion object {
        const val CAPACITY = 200

        fun of(context: Context) = AppModeRepository(File(context.noBackupFilesDir, FILE))

        private const val FILE = "app-modes"

        private const val ENGLISH = "e"
        private const val NATIVE = "n"
        private const val VISIT_ONLY = "-"
    }
}
