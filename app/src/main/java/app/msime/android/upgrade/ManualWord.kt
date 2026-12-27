package app.msime.android.upgrade

import android.database.sqlite.SQLiteDatabase
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import java.io.File
import org.json.JSONObject

internal data class ManualWord(val dictionary: String, val key: String, val value: String)

private val RECEIPT_KINDS = listOf("pinyin", "wubi", "quick", "english", "wubi98", "cantonese", "wubixsj")
private val EDITED_ON_THE_PAGE = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")
private const val ALREADY_PRESENT = "already_present;"
private const val NO_ITEM = "none;"

internal fun manualWords(legacy: LegacyData, scratch: File): Set<ManualWord> {
    val receipts = runCatching { readingCopy(legacy.journal, scratch) { it.editedByHand() } }.getOrDefault(emptyList())
    return (receipts + ownCollections(legacy.collections)).toSet()
}

private fun SQLiteDatabase.editedByHand(): List<ManualWord> {
    if (columns("personal_dictionary_receipts").isEmpty()) return emptyList()
    return rawQuery("SELECT request_id,payload FROM personal_dictionary_receipts", null).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                if (!EDITED_ON_THE_PAGE.matches(cursor.getString(0))) continue
                replacement(cursor.getString(1).toByteArray())?.let(::add)
            }
        }
    }
}

private fun replacement(payload: ByteArray): ManualWord? = runCatching {
    val reader = ReceiptReader(payload)
    reader.skip(ALREADY_PRESENT)
    reader.item()
    reader.item()
}.getOrNull()

private class ReceiptReader(private val bytes: ByteArray) {
    private var at = 0

    fun skip(text: String): Boolean {
        val expected = text.toByteArray()
        val there = at + expected.size <= bytes.size && expected.indices.all { bytes[at + it] == expected[it] }
        if (there) at += expected.size
        return there
    }

    fun item(): ManualWord? {
        if (skip(NO_ITEM)) return null
        val kind = RECEIPT_KINDS[until(';').toInt()]
        until(';')
        val key = counted()
        return ManualWord(kind, key, counted())
    }

    private fun until(end: Char): String {
        val start = at
        while (bytes[at] != end.code.toByte()) at++
        return String(bytes, start, at++ - start)
    }

    private fun counted(): String {
        val length = until(':').toInt()
        val text = String(bytes, at, length)
        at += length
        return text
    }
}

private fun ownCollections(index: File): List<ManualWord> = runCatching {
    val collections = JSONObject(boundedJson(index.readText(), MAX_OWN_FILE_JSON_ELEMENTS)).getJSONArray("collections")
    (0 until collections.length()).map(collections::getJSONObject)
        .filter { it.optJSONObject("source")?.optString("type") == "user" }
        .flatMap { own -> entriesOf(File(index.parentFile, own.getString("id") + ".json")) }
}.getOrDefault(emptyList())

private fun entriesOf(collection: File): List<ManualWord> = runCatching {
    val entries = JSONObject(boundedJson(collection.readText(), MAX_OWN_FILE_JSON_ELEMENTS)).getJSONArray("entries")
    (0 until entries.length()).map(entries::getJSONObject)
        .map { ManualWord(it.getString("kind"), it.getString("key"), it.getString("value")) }
}.getOrDefault(emptyList())
