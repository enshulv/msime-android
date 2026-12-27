package app.msime.android.upgrade

import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import org.json.JSONObject

private const val COMMON_CODE = "cyy"
private const val COMMON_WEIGHT = 10
private const val ENABLED_WEIGHT = -1L
private const val ADDED_BACK_WEIGHT = -100_000L

internal fun planShortcutPhrases(operations: List<Operation>): List<String> =
    operations.filter { it.dictionary == "quick" }.map {
        if (it.deleted) {
            record("phrase-remove", it.key, it.value, it.updatedAt)
        } else {
            record("phrase", it.key, it.value, it.weight, it.updatedAt)
        }
    }

internal fun broughtCount(records: List<String>): Int = records.count { it.startsWith("phrase\t") }

internal fun planEnabledTables(tables: List<PhraseTable>, journal: List<Operation>): List<String> {
    val quick = journal.filter { it.dictionary == "quick" }.associateBy { it.key to it.value }
    val phrases = tables.flatMap { it.phrases }.distinctBy { it.code to it.text }
        .filter { quick[it.code to it.text]?.deleted != false }
    return phrases.mapIndexed { index, phrase ->
        val removed = quick[phrase.code to phrase.text]?.updatedAt ?: -1
        record("phrase", phrase.code, phrase.text, ENABLED_WEIGHT - index, removed + 1)
    }
}

internal fun planAddedTables(tables: List<PhraseTable>): List<String> = tables.flatMap { it.phrases }
    .distinctBy { it.code to it.text }
    .mapIndexed { index, phrase -> record("phrase", phrase.code, phrase.text, ADDED_BACK_WEIGHT - index, 0) }

internal fun planCommonPhrases(file: String, factory: Set<String>, seeded: Set<String>?): List<String> {
    val phrases = JSONObject(boundedJson(file, MAX_OWN_FILE_JSON_ELEMENTS)).getJSONArray("phrases")
    val texts = (0 until phrases.length()).map { phrases.getJSONObject(it).getString("text") }
    return planCommonPhrases(texts.filterNot { it in factory && (seeded == null || it in seeded) })
}

internal fun planCommonPhrases(texts: List<String>): List<String> = texts
    .filter { it.isNotEmpty() }
    .distinct()
    .map { record("phrase", COMMON_CODE, it, COMMON_WEIGHT, 0) }
