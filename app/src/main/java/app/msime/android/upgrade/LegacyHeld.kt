package app.msime.android.upgrade

import android.database.sqlite.SQLiteDatabase
import app.msime.android.settings.MAX_OWN_FILE_JSON_ELEMENTS
import app.msime.android.settings.boundedJson
import java.io.File
import org.json.JSONObject

private const val QUICK = "quick"

internal fun heldIn(category: Category, legacy: LegacyData, scratch: File): Int? = runCatching {
    when (category) {
        Category.WORDS -> journalled(legacy, scratch) { it != QUICK }

        Category.PHRASES -> journalled(legacy, scratch) { it == QUICK }

        Category.COMMON_PHRASES -> json(legacy.commonPhrases).getJSONArray("phrases").length()

        Category.PENDING -> pendingIn(legacy.pendingWords, "requests") +
            pendingIn(legacy.pendingCollections, "operations")

        Category.CLIPBOARD -> clipboardEntries(legacy.clipboard.readText()).size

        else -> null
    }
}.getOrNull()

private fun journalled(legacy: LegacyData, scratch: File, kind: (String) -> Boolean): Int =
    readingCopy(legacy.journal, scratch) { database: SQLiteDatabase ->
        database.operations().count { !it.deleted && kind(it.dictionary) }
    }

private fun json(file: File): JSONObject = JSONObject(boundedJson(file.readText(), MAX_OWN_FILE_JSON_ELEMENTS))

private fun pendingIn(file: File, name: String): Int = if (file.isFile) json(file).getJSONArray(name).length() else 0
