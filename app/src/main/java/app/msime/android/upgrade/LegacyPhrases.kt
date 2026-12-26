package app.msime.android.upgrade

import org.json.JSONObject

private const val COMMON_CODE = "cy"
private const val COMMON_WEIGHT = 10

internal fun planShortcutPhrases(operations: List<Operation>): List<String> =
    operations.filter { it.dictionary == "quick" }.map {
        if (it.deleted) {
            record("phrase-remove", it.key, it.value, it.updatedAt)
        } else {
            record("phrase", it.key, it.value, it.weight, it.updatedAt)
        }
    }

internal fun planCommonPhrases(file: String): List<String> {
    val phrases = JSONObject(file).getJSONArray("phrases")
    return planCommonPhrases((0 until phrases.length()).map { phrases.getJSONObject(it).getString("text") })
}

internal fun planCommonPhrases(texts: List<String>): List<String> = texts
    .filter { it.isNotEmpty() }
    .distinct()
    .map { record("phrase", COMMON_CODE, it, COMMON_WEIGHT, 0) }
