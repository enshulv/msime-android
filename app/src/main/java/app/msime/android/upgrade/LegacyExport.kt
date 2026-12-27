package app.msime.android.upgrade

import app.msime.android.clipboard.ClipboardHistory
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.ReleasedEdition
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.boundedJson
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Calendar
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import org.json.JSONException
import org.json.JSONObject

enum class ImportResult { IMPORTED, NOT_RECOGNIZED, DAMAGED, FAILED }

internal class Export(
    val values: Map<String, Any> = emptyMap(),
    val privacy: Map<String, Boolean> = emptyMap(),
    val ranked: List<String> = emptyList(),
    val records: List<String> = emptyList(),
    val clipboard: List<ClipboardHistory.Entry> = emptyList(),
    val edition: ReleasedEdition? = null,
    val replacement: Map<String, Any> = emptyMap(),
    val notes: Set<Note> = emptySet(),
    val phrasesKeptApart: Boolean = false,
    val codedPhrases: Int = 0,
    val commonPhrases: Int = 0,
    val skins: String? = null,
    val skinPreferences: JSONObject? = null
)

internal class Unrecognized : Exception()

private const val BACKUP_FORMAT = "msime-android-backup"
private const val DICTIONARY_FORMAT = "msime-dictionary-snapshot"
private const val CLIPBOARD_HEADING = "水杉剪贴板历史"
private const val LARGEST_BACKUP = 64 * 1024 * 1024
private const val ADDED_UNITS = 10_000_000_000L
private val SEPARATOR = Regex("^========== \\d+.*==========$")
private val TIME = Regex("(\\d+)年(\\d+)月(\\d+)日.*?(\\d{1,2}):(\\d{2})")
private val LABELS = Regex("\\A记录时间：[^\\n]*(\\n(?!正文：)[^\\n]*)*\\n正文：\\n?")
private val READING = Regex("[a-z']+")
private val ABSENT_FROM_BACKUP = mapOf(
    "soundEnabled" to SettingKeys.AndroidSoundMode.STORAGE,
    "hapticsEnabled" to SettingKeys.AndroidHapticMode.STORAGE
)
private val BACKUP_FEEDBACK = mapOf(
    "platform.android.sound_enabled" to "soundEnabled",
    "platform.android.haptics_enabled" to "hapticsEnabled"
)
private const val VOICE_PREFIX = "voice_input."
private const val SWIPE_UP_MINOR = 5
private val KINDS = setOf("pinyin", "wubi", "wubi98", "wubixsj", "quick", "english")

internal fun interface CodeTables {
    fun has(dictionary: String, code: String, word: String): Boolean
}

internal fun readExport(bytes: ByteArray, tables: CodeTables): Export {
    if (ZIP_HEADS.any(bytes::startsWith)) {
        if (!closed(bytes)) throw ZipException()
        return readBackup(bytes, tables)
    }
    val text = bytes.decodeToString().removePrefix("\uFEFF").replace("\r\n", "\n")
    return if (text.startsWith(CLIPBOARD_HEADING)) readClipboardText(text) else readWordList(text)
}

private val ZIP_HEADS = listOf(byteArrayOf(0x50, 0x4b, 0x03, 0x04), byteArrayOf(0x50, 0x4b, 0x05, 0x06))
private const val DIRECTORY_END = 22
private const val LONGEST_COMMENT = 65535

private fun ByteArray.startsWith(head: ByteArray): Boolean =
    size >= head.size && head.indices.all { this[it] == head[it] }

private fun closed(bytes: ByteArray): Boolean =
    (bytes.size - DIRECTORY_END downTo maxOf(0, bytes.size - DIRECTORY_END - LONGEST_COMMENT)).any { at ->
        bytes[at] == 'P'.code.toByte() && bytes[at + 1] == 'K'.code.toByte() &&
            bytes[at + 2] == 5.toByte() && bytes[at + 3] == 6.toByte()
    }

private fun editionNote(edition: ReleasedEdition): Note? = when (edition) {
    ReleasedEdition.PINYIN, ReleasedEdition.WUBI -> null
    ReleasedEdition.JAPANESE -> Note(NoteKind.EDITION_JAPANESE)
    ReleasedEdition.ZHUYIN -> Note(NoteKind.EDITION_ZHUYIN)
    ReleasedEdition.VIETNAMESE -> Note(NoteKind.EDITION_VIETNAMESE)
    ReleasedEdition.TIBETAN -> Note(NoteKind.EDITION_TIBETAN)
}

private fun readBackup(bytes: ByteArray, tables: CodeTables): Export {
    val entries = unzip(bytes)
    val manifest = entries.json("manifest.json") ?: throw Unrecognized()
    if (manifest.optString("format") != BACKUP_FORMAT || manifest.optInt("version") != 1) throw Unrecognized()
    manifest.optJSONObject("checksums")?.let { checksums ->
        for (name in checksums.keys()) {
            val content = checkNotNull(entries[name])
            check(sha256(content, content.size) == checksums.getString(name))
        }
    }
    val rows = entries["dictionary.ndjson"]?.let(::dictionaryRows).orEmpty()
    val (known, unknown) = rows.filter { it.getString("type") == "overlay" }
        .partition { it.getJSONObject("data").optString("kind") in KINDS }
    val operations = known.map(::operation).sortedByDescending { it.weight }
    val positions = rows.filter { it.getString("type") == "position" }.map {
        val data = it.getJSONObject("data")
        Position(data.getString("context"), data.getString("code"), data.getString("word"), data.getInt("position"))
    }
    val current = entries.json("preferences.json")?.getJSONObject("preferences")
    val local = entries.json("android-local.json") ?: JSONObject()
    val older = if (current == null) {
        readBackupSettings(
            entries.json("settings.json")?.optJSONObject("settings") ?: JSONObject(),
            local,
            swipedDown(manifest.optString("app_version"))
        )
    } else {
        null
    }
    val preferences = current ?: checkNotNull(older).preferences
    val sounds = feedbackOf(entries.json("settings.json")?.optJSONObject("settings"))
    val settings = older?.translated ?: translateSettings(preferences, local, sounds)
    val wubiProfile = preferences.optString("wubi_profile")
    val pins = planPins(operations, positions, preferences, older != null, tables)
    val words = pins.words
    val phrases = entries.json("phrases.json")?.getJSONArray("phrases")?.let { array ->
        planCommonPhrases((0 until array.length()).map { array.getString(it) })
    }.orEmpty()
    val absent = if (older == null) ABSENT_FROM_BACKUP.filterKeys { !sounds.has(it) }.values.toSet() else emptySet()
    val values = settings.values.filterKeys { it !in absent && !it.startsWith(VOICE_PREFIX) }
    val edition = ReleasedEdition.of(manifest.optString("edition"))
    val scheme = editionScheme(edition, wubiProfile, values)
    val notes = settings.unsupported + listOfNotNull(
        Note(NoteKind.BACKUP_PARTIAL).takeIf { older != null },
        Note(NoteKind.POSITIONS_UNCONVERTED, pins.unconverted).takeIf { pins.unconverted > 0 },
        Note(NoteKind.SKIPPED, unknown.size).takeIf { unknown.isNotEmpty() },
        edition?.let(::editionNote)
    )
    return Export(
        values = scheme.values + (SettingKeys.UtilityClipboardHistory.STORAGE to false),
        privacy = settings.privacy - SettingKeys.UtilityClipboardHistory.STORAGE,
        ranked = words.ranked,
        records = words.records + planShortcutPhrases(operations) + phrases,
        edition = edition,
        replacement = scheme.replacement,
        notes = notes,
        skins = entries["skins.json"]?.decodeToString(),
        skinPreferences = preferences,
        codedPhrases = broughtCount(planShortcutPhrases(operations)),
        commonPhrases = phrases.size,
        phrasesKeptApart = entries.json("preferences.json")?.optJSONObject("preferences")
            ?.optJSONObject("mixed_input")?.optBoolean("quick_phrase") != true
    )
}

private class Pins(val words: WordPlan, val unconverted: Int)

private fun planPins(
    operations: List<Operation>,
    positions: List<Position>,
    preferences: JSONObject,
    partial: Boolean,
    tables: CodeTables
): Pins {
    fun told(key: String) = !partial || preferences.has(key)
    val wubi = if (told("wubi_profile")) wubiDictionary(preferences) else null
    val readings = if (told("shuangpin_profile")) {
        runCatching {
            oldShuangpinReadings(preferences)
        }.getOrNull()
    } else {
        null
    }
    val own = operations.filterNot { it.deleted }.map { Triple(it.dictionary, it.key, it.value) }.toSet()
    val lexicon = object : Lexicon {
        override fun ranked(dictionary: String, key: String): List<String> = emptyList()

        override fun has(dictionary: String, key: String, value: String): Boolean =
            Triple(dictionary, key, value) in own || tables.has(dictionary, key, value)
    }
    val words = planWords(operations, positions, lexicon, wubi, readings)
    val spelledByKeys = readings == null && usesShuangpin(preferences)
    return Pins(words, words.unconverted + if (spelledByKeys) words.respellable else 0)
}

private fun feedbackOf(settings: JSONObject?): JSONObject {
    val sounds = JSONObject()
    for ((stored, name) in BACKUP_FEEDBACK) {
        if (settings?.has(stored) == true) sounds.put(name, settings.get(stored))
    }
    return sounds
}

private fun swipedDown(version: String): Boolean {
    val parts = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: return false }
    if (parts.size < 2) return false
    val (major, minor) = parts
    val patch = parts.getOrElse(2) { 0 }
    return major == 0 && (minor < SWIPE_UP_MINOR || (minor == SWIPE_UP_MINOR && patch < 1))
}

private fun unzip(bytes: ByteArray): Map<String, ByteArray> {
    var total = 0
    val entries = HashMap<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            val content = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = zip.read(buffer)
                if (read < 0) break
                total += read
                check(total <= LARGEST_BACKUP)
                content.write(buffer, 0, read)
            }
            entries[entry.name] = content.toByteArray()
        }
    }
    return entries
}

private fun Map<String, ByteArray>.json(name: String): JSONObject? = get(name)?.let {
    JSONObject(boundedJson(it.decodeToString(), MAX_OWN_FILE_JSON_ELEMENTS))
}

private fun sha256(bytes: ByteArray, length: Int): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update(bytes, 0, length)
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private fun dictionaryRows(bytes: ByteArray): List<JSONObject> {
    var end = bytes.size
    if (end > 0 && bytes[end - 1] == '\n'.code.toByte()) end--
    var start = end
    while (start > 0 && bytes[start - 1] != '\n'.code.toByte()) start--
    val footer = JSONObject(boundedJson(bytes.decodeToString(start, end)))
    val rows = bytes.decodeToString(0, start).split('\n').filter { it.isNotEmpty() }.map { JSONObject(boundedJson(it)) }
    check(footer.getString("type") == "footer")
    check(footer.getInt("records") == rows.size)
    check(footer.getString("sha256") == sha256(bytes, start))
    val header = rows.first()
    check(header.getString("type") == "header" && header.getString("format") == DICTIONARY_FORMAT)
    check(header.getInt("version") == 1)
    return rows.drop(1)
}

private fun operation(row: JSONObject): Operation {
    val data = row.getJSONObject("data")
    return Operation(
        data.getString("kind"),
        data.getString("code"),
        data.getString("word"),
        row.optBoolean("deleted"),
        data.optLong("weight"),
        data.optBoolean("user_inserted"),
        data.optLong("updated_at")
    )
}

private fun readWordList(text: String): Export {
    val rows = text.split('\n').filter { it.isNotBlank() }.map { it.split('\t') }
    val recognised = rows.isNotEmpty() && rows.all {
        it.size == 3 && it[0].isNotEmpty() && READING.matches(it[1]) && it[2].toLongOrNull() != null
    }
    if (!recognised) throw Unrecognized()
    return Export(records = rows.map { record("entry", "pinyin", it[1], it[0], ADDED_UNITS, 0, "added", 0) })
}

private fun readClipboardText(text: String): Export {
    val blocks = ArrayList<MutableList<String>>()
    val headings = ArrayList<String>()
    for (line in text.split('\n')) {
        if (SEPARATOR.matches(line)) {
            headings += line
            blocks += ArrayList<String>()
        } else {
            blocks.lastOrNull()?.add(line)
        }
    }
    val entries = blocks.indices.mapNotNull { index ->
        val block = blocks[index].joinToString("\n")
        val labels = LABELS.find(block)
        val body = if (labels == null) block else block.substring(labels.range.last + 1)
        val content = body.split('\n').dropLastWhile { it.isBlank() }.joinToString("\n")
        val recorded = labels?.let { TIME.find(it.value) }
        val time = recorded?.let(::localMillis) ?: (blocks.size - index).toLong()
        content.takeIf { it.isNotEmpty() }?.let { ClipboardHistory.Entry(it, time, "已置顶" in headings[index]) }
    }
    if (entries.isEmpty()) throw Unrecognized()
    return Export(clipboard = entries)
}

private fun localMillis(match: MatchResult): Long {
    val (year, month, day, hour, minute) = match.destructured
    return Calendar.getInstance().apply {
        clear()
        set(year.toInt(), month.toInt() - 1, day.toInt(), hour.toInt(), minute.toInt())
    }.timeInMillis
}

internal fun exportOrNull(bytes: ByteArray, tables: CodeTables): Pair<Export?, ImportResult> = try {
    readExport(bytes, tables) to ImportResult.IMPORTED
} catch (error: Unrecognized) {
    null to ImportResult.NOT_RECOGNIZED
} catch (error: JSONException) {
    null to ImportResult.DAMAGED
} catch (error: IOException) {
    null to ImportResult.DAMAGED
} catch (error: IllegalStateException) {
    null to ImportResult.DAMAGED
} catch (error: NoSuchElementException) {
    null to ImportResult.DAMAGED
}
