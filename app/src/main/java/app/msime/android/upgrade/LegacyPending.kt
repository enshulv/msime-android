package app.msime.android.upgrade

import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import org.json.JSONObject

private const val PENDING = "pending"
private const val PHRASE = "quickPhrase"
private const val ADDED_UNITS = 10_000_000_000L
private const val PHRASE_WEIGHT = 10
private val WORDS = setOf("pinyin", "wubi", "wubi98", "wubixsj", "english")

internal fun planPending(
    requests: String?,
    operations: String?,
    time: Long,
    heldElsewhere: (Collection<PinyinWord>) -> Set<PinyinWord>
): List<String> {
    val records = LinkedHashMap<Triple<String, String, String>, String>()
    val removals = LinkedHashSet<PinyinWord>()

    fun add(word: JSONObject?, removed: Boolean) {
        if (word == null) return
        val kind = word.getString("kind")
        val key = word.getString("key")
        val value = word.getString("value")
        if (kind == "pinyin") {
            if (removed) removals += PinyinWord(key, value) else removals -= PinyinWord(key, value)
        }
        val record = when {
            kind == PHRASE && removed -> record("phrase-remove", key, value, time)
            kind == PHRASE -> record("phrase", key, value, word.optInt("weight", PHRASE_WEIGHT), time)
            kind !in WORDS -> return
            removed -> record("delete", kind, key, value, time)
            else -> record("entry", kind, key, value, ADDED_UNITS, 0, "added", time)
        }
        records[Triple(kind, key, value)] = record
    }

    for (request in entries(requests, "requests")) {
        if (request.optString("status") != PENDING) continue
        add(request.optJSONObject("previous"), removed = true)
        add(request.optJSONObject("replacement"), removed = false)
    }
    for (operation in entries(operations, "operations")) {
        add(operation.optJSONObject("word"), removed = operation.getString("op") == "remove")
    }
    for (held in heldElsewhere(removals)) records.remove(Triple("pinyin", held.key, held.value))
    return records.values.toList()
}

private fun entries(file: String?, name: String): List<JSONObject> {
    if (file == null) return emptyList()
    val items = JSONObject(boundedJson(file, MAX_OWN_FILE_JSON_ELEMENTS)).getJSONArray(name)
    return (0 until items.length()).map { items.getJSONObject(it) }
}
