package app.msime.android.upgrade

import android.util.JsonReader
import android.util.JsonToken
import app.msime.android.data.sourceName
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import java.io.File
import org.json.JSONObject

private const val PINYIN = "pinyin"
private const val LARGEST_COLLECTION = 48L * 1024 * 1024
internal const val SEED_EXTENSION = "seed"
private val SEPARATORS = Regex("[' ]+")

internal data class SwitchedOff(val id: String, val name: String, val collection: File)

internal class OldEntry(val key: String, val value: String, val weight: Long)

internal data class PinyinWord(val key: String, val value: String)

internal typealias DictionaryReader = (SwitchedOff, (OldEntry) -> Unit) -> Unit

internal fun switchedOffDictionaries(index: File): List<SwitchedOff> = runCatching {
    val collections = JSONObject(boundedJson(index.readText(), MAX_OWN_FILE_JSON_ELEMENTS)).getJSONArray("collections")
    (0 until collections.length()).map(collections::getJSONObject)
        .filter { it.opt("enabled") == false && it.optString("kind") == PINYIN }
        .map {
            val id = it.getString("id")
            SwitchedOff(id, sourceName(it.optString("name"), id), File(index.parentFile, "$id.json"))
        }
}.getOrDefault(emptyList())

internal fun readEntries(dictionary: SwitchedOff, take: (OldEntry) -> Unit) {
    check(dictionary.collection.length() <= LARGEST_COLLECTION)
    JsonReader(dictionary.collection.bufferedReader()).use { reader ->
        var found = false
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() != "entries") {
                reader.skipValue()
                continue
            }
            found = true
            reader.beginArray()
            while (reader.hasNext()) take(reader.entry())
            reader.endArray()
        }
        reader.endObject()
        check(found && reader.peek() == JsonToken.END_DOCUMENT)
    }
}

private fun JsonReader.entry(): OldEntry {
    var key: String? = null
    var value: String? = null
    var weight = 0L
    beginObject()
    while (hasNext()) {
        when (nextName()) {
            "key" -> key = nextString()
            "value" -> value = nextString()
            "weight" -> weight = nextLong()
            else -> skipValue()
        }
    }
    endObject()
    return OldEntry(checkNotNull(key), checkNotNull(value), weight)
}

internal fun writeSeedText(dictionary: SwitchedOff, read: DictionaryReader, target: File): Int {
    var written = 0
    target.bufferedWriter().use { out ->
        read(dictionary) { entry ->
            if (entry.key.none { it < ' ' } && entry.value.none { it < ' ' }) {
                out.write("${entry.value}\t${entry.key}")
                if (entry.weight > 0) out.write("\t${entry.weight}")
                out.write("\n")
                written++
            }
        }
    }
    return written
}

internal fun heldBySwitchedOff(
    deleted: Collection<PinyinWord>,
    dictionaries: () -> List<SwitchedOff>,
    read: DictionaryReader
): Set<PinyinWord> {
    if (deleted.isEmpty()) return emptySet()
    val held = HashSet<PinyinWord>()
    runCatching {
        val wanted = deleted.groupBy { PinyinWord(spelled(it.key), it.value) }
        for (dictionary in dictionaries()) {
            runCatching {
                read(dictionary) { entry -> wanted[PinyinWord(spelled(entry.key), entry.value)]?.let(held::addAll) }
            }
        }
    }
    return held
}

private fun spelled(key: String): String = key.replace(SEPARATORS, "")
