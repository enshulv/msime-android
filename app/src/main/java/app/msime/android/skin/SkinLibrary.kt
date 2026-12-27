/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.skin

import android.content.Context
import android.icu.text.BreakIterator
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

const val MAX_SKINS = 200
const val MAX_IMPORT_CHARS = 16 * 1024 * 1024
const val MAX_SKIN_NAME = 32

private const val MAX_SKIN_NAME_BYTES = 2_048
private const val MAX_ID_BYTES = 128
private const val MAX_IMPORT_CONTAINERS = 1_500
private const val MAX_IMPORT_DEPTH = 32
private const val BEFORE_A_STRING = "[{,:;=>\uFEFF"
private const val MAX_IMPORT_SEPARATORS = 100_000
private const val COPY_PREFIX = "copy"

private const val INDEX = "index.json"
private const val BROKEN_INDEX = "index.json.broken"
private const val CACHED_IN_USE = 2
private const val COPY_MARK_BYTES = 6

data class SkinEntry(val id: String, val name: String, val updatedAt: Long)

data class ImportOutcome(val added: Int, val skipped: Int, val failed: Int, val ids: Map<String, String>)

private data class Stored(val entry: SkinEntry, val file: String)

private data class Stamp(val revision: Long, val files: List<Long>)

private class Merge(val id: String?, val added: Boolean)

private class InUse(val stamp: Stamp, val file: File, val design: SkinDesign)

class SkinLibrary(private val directory: File, private val clock: () -> Long = System::currentTimeMillis) {
    private val index = File(directory, INDEX)

    fun list(): List<SkinEntry> = synchronized(LOCK) { readable().map { it.entry } }

    fun design(id: String): SkinDesign? = synchronized(LOCK) {
        readable().firstOrNull { it.entry.id == id }?.let { read(File(directory, it.file)) }
    }

    fun current(id: String): SkinDesign? = synchronized(LOCK) {
        val key = index.absolutePath to id
        val cached = inUse[key]
        if (cached != null && cached.stamp == stamp(cached.file)) return cached.design
        val file = readable().firstOrNull { it.entry.id == id }?.let { File(directory, it.file) }
        val design = file?.let(::read)
        if (file == null || design == null) {
            inUse.remove(key)
        } else {
            inUse[key] = InUse(stamp(file), file, design)
        }
        design
    }

    fun save(name: String, design: SkinDesign, id: String? = null): String? = synchronized(LOCK) {
        val kept = validName(name) ?: return null
        if (id != null && !validId(id)) return null
        put(SkinEntry(id ?: UUID.randomUUID().toString(), kept, clock()), design)
    }

    fun rename(id: String, name: String): Boolean = synchronized(LOCK) {
        val kept = validName(name) ?: return false
        val skins = stored()
        val old = skins.firstOrNull { it.entry.id == id } ?: return false
        val renamed = old.copy(entry = SkinEntry(id, kept, clock()))
        read(File(directory, old.file))?.let { write(renamed, it) }
        writeIndex(skins.map { if (it === old) renamed else it })
        true
    }

    fun delete(id: String): Boolean = synchronized(LOCK) {
        val skins = stored()
        val gone = skins.firstOrNull { it.entry.id == id } ?: return false
        writeIndex(skins - gone)
        AtomicFile(File(directory, gone.file)).delete()
        true
    }

    fun export(id: String): String? = synchronized(LOCK) {
        val skin = readable().firstOrNull { it.entry.id == id } ?: return null
        val design = read(File(directory, skin.file)) ?: return null
        JSONArray().put(record(skin.entry, design)).toString() + "\n"
    }

    fun exportAll(): String = synchronized(LOCK) {
        val records = readable().mapNotNull { skin ->
            read(File(directory, skin.file))?.let { record(skin.entry, it) }
        }
        JSONArray(records).toString() + "\n"
    }

    fun importAll(text: String, copySuffix: String): ImportOutcome? {
        val items = parsed(text) ?: return null
        var outcome = ImportOutcome(added = 0, skipped = 0, failed = 0, ids = emptyMap())
        for (position in 0 until items.length()) {
            outcome = import(items.optJSONObject(position), copySuffix, outcome)
        }
        return outcome
    }

    fun keep(name: String, design: SkinDesign, id: String, copySuffix: String): String? =
        synchronized(LOCK) { merge(SkinEntry(id, name, clock()), design, copySuffix).id }

    private fun import(item: JSONObject?, copySuffix: String, so: ImportOutcome): ImportOutcome {
        val failed = so.copy(failed = so.failed + 1)
        val id = (item?.opt("id") as? String)?.takeIf(::validId) ?: return failed
        val name = (item.opt("name") as? String)?.let(::validName) ?: return failed
        val design = item.optJSONObject("design")?.let(SkinDesign::fromStored) ?: return failed
        val updatedAt = (item.opt("updated_at") as? Number)?.toLong() ?: 0L
        val merged = synchronized(LOCK) { merge(SkinEntry(id, name, updatedAt), design, copySuffix) }
        val target = merged.id ?: return failed
        val known = so.copy(ids = so.ids + (id to target))
        return if (merged.added) known.copy(added = so.added + 1) else known.copy(skipped = so.skipped + 1)
    }

    private fun merge(wanted: SkinEntry, design: SkinDesign, copySuffix: String): Merge {
        val skins = stored()
        fun holding(id: String) = skins.firstOrNull { it.entry.id == id }
        val own = holding(wanted.id) ?: return Merge(put(wanted, design), added = true)
        if (matches(own, design)) return Merge(wanted.id, added = false)
        var copy = copyId(wanted.id, design)
        val earlier = holding(copy)
        if (earlier != null) {
            if (matches(earlier, design)) return Merge(copy, added = false)
            copy = UUID.randomUUID().toString()
        }
        return Merge(put(SkinEntry(copy, copyName(wanted.name, copySuffix), wanted.updatedAt), design), added = true)
    }

    private fun matches(skin: Stored, design: SkinDesign) = read(File(directory, skin.file)) == design

    private fun copyId(id: String, design: SkinDesign): String {
        val content = design.toJson(photo = true).toString()
        val derived = "$id~" + mark(content)
        return if (validId(derived)) derived else "$COPY_PREFIX~" + mark(id + content)
    }

    private fun put(entry: SkinEntry, design: SkinDesign): String? {
        val skins = stored()
        val old = skins.firstOrNull { it.entry.id == entry.id }
        if (old == null && skins.size >= MAX_SKINS) return null
        val skin = Stored(entry, old?.file ?: (UUID.randomUUID().toString() + ".json"))
        write(skin, design)
        writeIndex(if (old == null) skins + skin else skins.map { if (it === old) skin else it })
        return entry.id
    }

    private fun stored(): List<Stored> {
        val text = try {
            String(AtomicFile(index).readFully())
        } catch (error: FileNotFoundException) {
            return emptyList()
        }
        return try {
            val items = JSONArray(text)
            (0 until items.length()).map { position ->
                val item = items.getJSONObject(position)
                Stored(entry(item), item.getString("file"))
            }
        } catch (error: JSONException) {
            rebuilt(text)
        }
    }

    private fun readable(): List<Stored> = try {
        stored()
    } catch (error: IOException) {
        emptyList()
    }

    private fun rebuilt(broken: String): List<Stored> {
        runCatching { File(directory, BROKEN_INDEX).writeText(broken) }
        val found = directory.listFiles().orEmpty()
            .filter { it.name != INDEX && it.name.endsWith(".json") }
            .mapNotNull { file -> runCatching { Stored(entry(json(file)), file.name) }.getOrNull() }
            .sortedBy { it.entry.updatedAt }
        runCatching { writeIndex(found) }
        return found
    }

    private fun entry(item: JSONObject) =
        SkinEntry(item.getString("id"), item.getString("name"), item.getLong("updated_at"))

    private fun record(entry: SkinEntry, design: SkinDesign): JSONObject = JSONObject()
        .put("id", entry.id)
        .put("name", entry.name)
        .put("design", design.toJson(photo = true))
        .put("updated_at", entry.updatedAt)

    private fun json(file: File) = JSONObject(String(AtomicFile(file).readFully()))

    private fun read(file: File): SkinDesign? =
        runCatching { SkinDesign.fromStored(json(file).getJSONObject("design")) }.getOrNull()

    private fun write(skin: Stored, design: SkinDesign) {
        replace(File(directory, skin.file), record(skin.entry, design).toString())
    }

    private fun writeIndex(skins: List<Stored>) {
        val items = skins.map {
            JSONObject()
                .put("id", it.entry.id)
                .put("name", it.entry.name)
                .put("updated_at", it.entry.updatedAt)
                .put("file", it.file)
        }
        replace(index, JSONArray(items).toString())
    }

    private fun replace(file: File, content: String) {
        directory.mkdirs()
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(content.toByteArray())
        } catch (error: Throwable) {
            atomic.failWrite(stream)
            throw error
        }
        atomic.finishWrite(stream)
        revision++
    }

    private fun stamp(file: File) =
        Stamp(revision, listOf(index.lastModified(), index.length(), file.lastModified(), file.length()))

    private fun mark(content: String): String = MessageDigest.getInstance("SHA-256")
        .digest(content.toByteArray())
        .take(COPY_MARK_BYTES)
        .joinToString("") { "%02x".format(it) }

    companion object {
        const val DIRECTORY = "keyboard_skins"

        private val LOCK = Any()
        private var revision = 0L
        private val inUse = object : LinkedHashMap<Pair<String, String>, InUse>(CACHED_IN_USE, 1f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Pair<String, String>, InUse>) = size > CACHED_IN_USE
        }

        fun of(context: Context): SkinLibrary = SkinLibrary(File(context.filesDir, SkinLibrary.DIRECTORY))

        fun countIn(text: String): Int? = parsed(text)?.length()

        private fun parsed(text: String): JSONArray? {
            if (text.length > MAX_IMPORT_CHARS || tooIntricate(text)) return null
            return try {
                JSONArray(text)
            } catch (error: JSONException) {
                null
            }
        }

        private fun tooIntricate(text: String): Boolean {
            var containers = 0
            var separators = 0
            for (character in text) {
                when (character) {
                    '[', '{' -> containers++
                    ',', ';' -> separators++
                }
            }
            return containers > MAX_IMPORT_CONTAINERS || separators > MAX_IMPORT_SEPARATORS || tooDeep(text)
        }

        private fun tooDeep(text: String): Boolean {
            var depth = 0
            var quote: Char? = null
            var escaped = false
            var before = ','
            for (character in text) {
                if (quote != null) {
                    when {
                        escaped -> escaped = false
                        character == '\\' -> escaped = true
                        character == quote -> quote = null
                    }
                    before = character
                    continue
                }
                when (character) {
                    '"', '\'' -> if (before in BEFORE_A_STRING) quote = character else return true
                    '/', '#' -> return true
                    '[', '{' -> if (++depth > MAX_IMPORT_DEPTH) return true
                    ']', '}' -> depth--
                }
                if (!character.isWhitespace()) before = character
            }
            return false
        }

        fun validName(name: String): String? = name.trim().takeIf {
            it.isNotEmpty() && it.toByteArray().size <= MAX_SKIN_NAME_BYTES && characters(it) <= MAX_SKIN_NAME
        }

        private fun validId(id: String): Boolean =
            id.isNotEmpty() && id.toByteArray().size <= MAX_ID_BYTES && id.none { it.isISOControl() }

        private fun characterEnds(text: String): List<Int> {
            val boundaries = BreakIterator.getCharacterInstance()
            boundaries.setText(text)
            boundaries.first()
            return generateSequence { boundaries.next().takeIf { it != BreakIterator.DONE } }.toList()
        }

        private fun characters(text: String): Int = characterEnds(text).size

        private fun copyName(name: String, suffix: String): String {
            val room = MAX_SKIN_NAME - characters(suffix)
            val bytes = MAX_SKIN_NAME_BYTES - suffix.toByteArray().size
            val end = characterEnds(name).take(room).lastOrNull { name.substring(0, it).toByteArray().size <= bytes }
            return name.substring(0, end ?: 0) + suffix
        }
    }
}
