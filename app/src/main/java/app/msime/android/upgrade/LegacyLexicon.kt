package app.msime.android.upgrade

import android.database.sqlite.SQLiteDatabase

private const val LONGEST_TABLED_READING = 7

internal interface Lexicon {
    fun ranked(dictionary: String, key: String): List<String>

    fun has(dictionary: String, key: String, value: String): Boolean = value in ranked(dictionary, key)
}

internal object NoLexicon : Lexicon {
    override fun ranked(dictionary: String, key: String): List<String> = emptyList()
}

internal class DatabaseLexicon(private val database: SQLiteDatabase) : Lexicon {
    private val tables = HashMap<String, Boolean>()

    override fun ranked(dictionary: String, key: String): List<String> {
        val table = tableOf(dictionary, key)?.takeIf(::exists) ?: return emptyList()
        return database.rawQuery("SELECT value FROM $table WHERE key=? ORDER BY weight DESC", arrayOf(key))
            .use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
    }

    private fun tableOf(dictionary: String, key: String): String? = when (dictionary) {
        "pinyin" -> key.firstOrNull()?.takeIf { it in 'a'..'z' }?.let { initial ->
            val syllables = key.count { it == '\'' } + 1
            val length = if (syllables > LONGEST_TABLED_READING) "others" else syllables.toString()
            "tbl_${length}_$initial"
        }

        "wubi" -> "wubi86"

        "wubi98", "wubixsj" -> dictionary

        else -> null
    }

    private fun exists(table: String): Boolean = tables.getOrPut(table) { database.columns(table).isNotEmpty() }
}
