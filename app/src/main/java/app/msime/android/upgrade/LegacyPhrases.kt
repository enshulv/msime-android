package app.msime.android.upgrade

import app.msime.android.data.COMMON_PHRASE_CODE
import app.msime.android.packs.PackPhrase
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import org.json.JSONObject

private const val COMMON_WEIGHT = 10

internal fun planShortcutPhrases(operations: List<Operation>): List<String> =
    operations.filter { it.dictionary == "quick" }.map {
        if (it.deleted) {
            record("phrase-remove", it.key, it.value, it.updatedAt)
        } else {
            record("phrase", it.key, it.value, it.weight, it.updatedAt)
        }
    }

internal fun broughtCount(records: List<String>): Int = records.count { it.startsWith("phrase\t") }

internal fun tablePhraseCount(phrases: List<PackPhrase>, journal: List<Operation>): Int {
    val typed = journal.filter { it.dictionary == "quick" && !it.deleted }.map { it.key to it.value }.toSet()
    return phrases.map { it.code to it.text }.distinct().count { it !in typed }
}

internal fun planCommonPhrases(file: String, factory: Set<String>, seeded: Set<String>?): List<String> {
    val phrases = JSONObject(boundedJson(file, MAX_OWN_FILE_JSON_ELEMENTS)).getJSONArray("phrases")
    val texts = (0 until phrases.length()).map { phrases.getJSONObject(it).getString("text") }
    return planCommonPhrases(texts.filterNot { it in factory && (seeded == null || it in seeded) })
}

internal fun planCommonPhrases(texts: List<String>): List<String> = texts
    .filter { it.isNotEmpty() }
    .distinct()
    .map { record("phrase", COMMON_PHRASE_CODE, it, COMMON_WEIGHT, 0) }
