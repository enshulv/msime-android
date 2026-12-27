package app.msime.android.packs

private const val LARGEST_HELPCODE = 1024 * 1024
private const val LARGEST_WORDBOOK = 4 * 1024 * 1024
private const val MOST_WORDS = 20_000
private const val LONGEST_WORD = 64
private const val LONGEST_SOUND = 64
private const val LONGEST_MEANING = 256
private const val LONGEST_WORDBOOK_ID = 59
private const val LONGEST_WORDBOOK_NAME = 64
private const val LAST_ASCII = 0x7f
private val WORDBOOK_ID = Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?")
private val HELPCODE = Regex("[a-z]{1,2}")

private fun lines(files: PackFiles, name: String, extension: String, largest: Int): List<String> {
    val text = decodeUtf8(files.data(name, extension, largest).readBytes()) ?: refuse(PackProblem.DATA_FILE, name)
    return text.removePrefix("\uFEFF").split('\n').map { it.removeSuffix("\r") }
}

private fun length(text: String): Int = text.codePointCount(0, text.length)

private fun ideograph(text: String): Boolean {
    if (text.isEmpty() || length(text) != 1) return false
    val point = text.codePointAt(0)
    return point > LAST_ASCII && !Character.isWhitespace(point) && !Character.isSpaceChar(point) &&
        !Character.isISOControl(point)
}

internal fun helpcodeTable(table: Fields, files: PackFiles): PackContent.Helpcode {
    table.only("table")
    val name = table.string("table")
    val seen = HashSet<String>()
    lines(files, name, "txt", LARGEST_HELPCODE).forEachIndexed { index, line ->
        if (line.isEmpty() || line.startsWith("#")) return@forEachIndexed
        val character = line.substringBefore('=', "")
        if (!ideograph(character) || !HELPCODE.matches(line.substringAfter('=', "")) || !seen.add(character)) {
            refuse(PackProblem.DATA_FILE, "$name:${index + 1}")
        }
    }
    if (seen.isEmpty()) refuse(PackProblem.DATA_FILE, name)
    return PackContent.Helpcode(name)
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
