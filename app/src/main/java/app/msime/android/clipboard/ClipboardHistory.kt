/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 *
 * Pinning / sorting / limits / validation ported from the project's own
 * upstream ../msime crates/client-core/src/clipboard.rs.
 */
package app.msime.android.clipboard

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import app.msime.android.privacy.RecordPermit

class ClipboardHistory(context: Context) {
    class Entry(@JvmField val text: String, @JvmField var timestampMs: Long, @JvmField var pinned: Boolean)

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("msime_clipboard", Context.MODE_PRIVATE)
    private val entries = ArrayList<Entry>()
    private var limit = DEFAULT_LIMIT
    private var lastTimestamp = 0L
    private var stored: String? = null

    init {
        load()
    }

    fun setLimit(limit: Int) {
        refresh()
        this.limit = if (limit > 0) limit else DEFAULT_LIMIT
        if (trim()) save()
    }

    fun limit(): Int = limit

    private fun load() {
        entries.clear()
        lastTimestamp = 0L
        val raw = prefs.getString(KEY, "")
        stored = raw
        if (raw.isNullOrEmpty()) return
        for (line in raw.split('\n')) {
            if (line.isEmpty()) continue
            try {
                val decoded = String(Base64.decode(line, Base64.NO_WRAP), Charsets.UTF_8)
                val text: String
                var timestamp = 0L
                var pinned = false
                if (decoded.startsWith("P\t") || decoded.startsWith("T\t")) {
                    pinned = decoded[0] == 'P'
                    val rest = decoded.substring(2)
                    val tab = rest.indexOf('\t')
                    if (tab >= 0) {
                        try {
                            timestamp = rest.substring(0, tab).toLong()
                        } catch (ignored: NumberFormatException) {
                        }
                        text = rest.substring(tab + 1)
                    } else {
                        text = rest
                    }
                } else {
                    text = decoded
                }
                if (!isValid(text)) continue
                entries.add(Entry(text, timestamp, pinned))
                if (timestamp > lastTimestamp) lastTimestamp = timestamp
            } catch (ignored: Exception) {
            }
        }
        sort()
    }

    private fun save() {
        val sb = StringBuilder()
        for (entry in entries) {
            if (sb.isNotEmpty()) sb.append('\n')
            val payload = (if (entry.pinned) "P\t" else "T\t") + entry.timestampMs + "\t" + entry.text
            sb.append(Base64.encodeToString(payload.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
        }
        val raw = sb.toString()
        stored = raw
        prefs.edit().putString(KEY, raw).apply()
    }

    private fun refresh() {
        if (prefs.getString(KEY, "") != stored) load()
    }

    private fun sort() {
        entries.sortWith { a, b ->
            if (a.pinned != b.pinned) {
                if (a.pinned) -1 else 1
            } else {
                b.timestampMs.compareTo(a.timestampMs)
            }
        }
    }

    private fun trim(): Boolean {
        var removed = false
        while (entries.size > limit) {
            val removeIndex = entries.indexOfLast { !it.pinned }
            if (removeIndex < 0) break
            entries.removeAt(removeIndex)
            removed = true
        }
        return removed
    }

    fun add(permit: RecordPermit, text: String?): Boolean {
        val normalized = normalizeText(text)
        if (!permit.current || !isValid(normalized)) return false
        refresh()
        val timestamp = maxOf(System.currentTimeMillis(), lastTimestamp + 1)
        lastTimestamp = timestamp
        val existing = entries.indexOfFirst { it.text == normalized }
        if (existing >= 0) {
            val entry = entries.removeAt(existing)
            entry.timestampMs = timestamp
            entries.add(entry)
        } else {
            entries.add(Entry(normalized, timestamp, false))
        }
        sort()
        trim()
        save()
        return true
    }

    fun adopt(older: List<Entry>): Int {
        refresh()
        val known = entries.mapTo(HashSet()) { it.text }
        var refused = 0
        for (entry in older) {
            val text = normalizeText(entry.text)
            if (text != entry.text.trimEnd('\u0000', '\r') || (!isValid(text) && text.isNotBlank())) {
                refused++
                continue
            }
            if (!isValid(text) || !known.add(text)) continue
            entries.add(Entry(text, entry.timestampMs, entry.pinned))
            if (entry.timestampMs > lastTimestamp) lastTimestamp = entry.timestampMs
        }
        sort()
        val before = entries.size
        trim()
        save()
        return refused + before - entries.size
    }

    fun persist(): Boolean = prefs.edit().commit()

    fun entries(): List<String> {
        refresh()
        return entries.mapTo(ArrayList(entries.size)) { it.text }
    }

    fun entryList(): List<Entry> {
        refresh()
        return ArrayList(entries)
    }

    fun remove(text: String): Boolean {
        refresh()
        val index = entries.indexOfFirst { it.text == text }
        if (index < 0) return false
        entries.removeAt(index)
        save()
        return true
    }

    fun setPinned(text: String, pinned: Boolean): Boolean {
        refresh()
        val entry = entries.firstOrNull { it.text == text } ?: return false
        if (entry.pinned != pinned) {
            entry.pinned = pinned
            sort()
            save()
        }
        return true
    }

    fun isPinned(text: String): Boolean {
        refresh()
        return entries.firstOrNull { it.text == text }?.pinned ?: false
    }

    fun clear(keepPinned: Boolean = false) {
        refresh()
        entries.removeAll { !keepPinned || !it.pinned }
        save()
    }

    companion object {
        private const val KEY = "clipboard_history_v1"
        private const val MAX_MOBILE_TEXT_CHARACTERS = 10000
        private const val DEFAULT_LIMIT = 50

        fun normalizeText(text: String?): String {
            if (text == null) return ""
            var end = text.length
            while (end > 0) {
                val c = text[end - 1]
                if (c == '\u0000' || c == '\r') end-- else break
            }
            val result = text.substring(0, end)
            if (result.codePointCount(0, result.length) <= MAX_MOBILE_TEXT_CHARACTERS) return result
            return result.substring(0, result.offsetByCodePoints(0, MAX_MOBILE_TEXT_CHARACTERS))
        }

        fun isValid(text: String?): Boolean {
            if (text == null) return false
            if (text.trim { it <= ' ' }.isEmpty()) return false
            if (text.indexOf('\u0000') >= 0) return false
            if (text.codePointCount(0, text.length) > MAX_MOBILE_TEXT_CHARACTERS) return false
            return text.toByteArray(Charsets.UTF_8).size <= 100_000
        }
    }
}
