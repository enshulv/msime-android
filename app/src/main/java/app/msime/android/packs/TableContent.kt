package app.msime.android.packs

import app.msime.android.settings.readHelpcodeRows

private const val LARGEST_HELPCODE = 1024 * 1024
private const val LARGEST_WORDBOOK = 4 * 1024 * 1024
private const val MOST_WORDS = 20_000
private const val LONGEST_WORD = 64
private const val LONGEST_SOUND = 64
private const val LONGEST_MEANING = 256
private const val LONGEST_WORDBOOK_ID = 59
private const val LONGEST_WORDBOOK_NAME = 64
private val WORDBOOK_ID = Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?")

private fun lines(files: PackFiles, name: String, extension: String, largest: Int): List<String> {
    val text = decodeUtf8(files.data(name, extension, largest).readBytes()) ?: refuse(PackProblem.DATA_FILE, name)
    return text.removePrefix("\uFEFF").split('\n').map { it.removeSuffix("\r") }
}

private fun length(text: String): Int = text.codePointCount(0, text.length)

internal fun helpcodeTable(table: Fields, files: PackFiles): PackContent.Helpcode {
    table.only("table")
    val name = table.string("table")
    val bytes = files.data(name, "txt", LARGEST_HELPCODE).readBytes()
    if (decodeUtf8(bytes) == null) refuse(PackProblem.DATA_FILE, name)
    val rows = readHelpcodeRows(bytes)
    if (rows.characters == 0) refuse(PackProblem.DATA_FILE, name)
    return PackContent.Helpcode(name, rows.skipped.size)
}

internal fun wordList(table: Fields, files: PackFiles, id: String, name: String): PackContent.Wordbook {
    table.only("file")
    if (!WORDBOOK_ID.matches(id) || id.length > LONGEST_WORDBOOK_ID) refuse(PackProblem.FIELD, "id")
    if (length(name) > LONGEST_WORDBOOK_NAME) refuse(PackProblem.FIELD, "name")
    val file = table.string("file")
    val words = HashSet<String>()
    lines(files, file, "tsv", LARGEST_WORDBOOK).forEachIndexed { index, line ->
        if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
        val columns = line.split('\t')
        val fits = columns.size in 2..3 && columns.none { cell -> cell.any { it.isISOControl() } } &&
            length(columns.first()) in 1..LONGEST_WORD && length(columns.last()) in 1..LONGEST_MEANING &&
            (columns.size == 2 || length(columns[1]) <= LONGEST_SOUND)
        if (!fits || !words.add(columns.first()) || words.size > MOST_WORDS) {
            refuse(PackProblem.DATA_FILE, "$file:${index + 1}")
        }
    }
    if (words.isEmpty()) refuse(PackProblem.DATA_FILE, file)
    return PackContent.Wordbook(file)
}
