package app.msime.android.packs

private const val MOST_ROWS = 2000
private const val LONGEST_TEXT = 199
private val POSITIONS = 1L..100L
private val CODE = Regex("[a-z]{1,32}")

internal fun phrases(fields: Fields): PackContent.PhraseList {
    val seen = HashSet<Pair<String, String>>()
    val rows = fields.tables("phrases", 1..MOST_ROWS).map { row ->
        row.only("key", "text", "position")
        val code = row.string("key").also { row.check("key", CODE.matches(it)) }
        val text = row.string("text").also { row.check("text", plain(it) && it.length <= LONGEST_TEXT) }
        val position = if (row.has("position")) row.integer("position", POSITIONS).toInt() else null
        row.check("text", seen.add(code to text))
        PackPhrase(code, text, position)
    }
    return PackContent.PhraseList(rows)
}
