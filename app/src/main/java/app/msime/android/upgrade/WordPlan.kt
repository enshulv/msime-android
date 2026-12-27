package app.msime.android.upgrade

private const val PINNED = 10_000_000
private const val RANKS_KEPT = 20
private const val ADDED_WEIGHT = 10_000_000_000L
private val WUBI = setOf("wubi", "wubi98", "wubixsj")
private val DELETABLE = WUBI + "pinyin" + "english"
private const val ENGLISH_CONTEXT = "english:"

internal class WordPlan(
    val ranked: List<String>,
    val records: List<String>,
    val skipped: Int,
    val beyondKept: Int,
    val unconverted: Int,
    val copies: List<String>,
    val respellable: Boolean
)

internal fun planWords(
    operations: List<Operation>,
    positions: List<Position>,
    lexicon: Lexicon,
    currentWubi: String?,
    shuangpin: ((List<String>) -> List<String>)? = null,
    manual: Set<ManualWord> = emptySet()
): WordPlan {
    val ranked = ArrayList<String>()
    var beyondKept = 0
    val removed = operations.filter { it.deleted }.groupBy({ it.dictionary to it.key }, { it.value })
    for ((word, rows) in operations.filter(::ranks).groupBy { it.dictionary to it.key }) {
        val (dictionary, key) = word
        val deleted = removed[word].orEmpty().toSet()
        val order = lexicon.ranked(dictionary, key).ifEmpty { rows.map { it.value } }.filter { it !in deleted }
        val picked = rows.map { it.value }.toSet()
        val head = order.take(RANKS_KEPT)
        val learned = rows.filterNot { it.userInserted }.map { it.value }.toSet()
        beyondKept += order.drop(RANKS_KEPT).count { it in learned }
        val lowest = head.indexOfLast { it in picked }
        head.take(lowest + 1).forEachIndexed { rank, value ->
            if (plain(key) && plain(value)) ranked += "$key\t$value\t${PINNED + lowest - rank}"
        }
    }
    val (kept, refused) = operations.partition { clean(it.key) && clean(it.value) }
    val fixed = positions.flatMap { position -> fixed(position, lexicon, currentWubi).map { position to it } }
    val pinyin = fixed.filter { it.second.isPinyin }.map { it.first }
    val typed = shuangpin?.let { encode -> keyed(pinyin, encode) }
    return WordPlan(
        ranked,
        records(kept, manual) + fixed.map { it.second.record } + typed?.records.orEmpty(),
        refused.size,
        beyondKept,
        typed?.unconverted ?: 0,
        typed?.records.orEmpty(),
        pinyin.any { it.context.length > 1 }
    )
}

private class Fixed(val record: String, val isPinyin: Boolean)

private class Keyed(val records: List<String>, val unconverted: Int)

private fun keyed(positions: List<Position>, encode: (List<String>) -> List<String>): Keyed {
    val spelled = positions.filter { it.context.length > 1 }
    if (spelled.isEmpty()) return Keyed(emptyList(), 0)
    val pairs = spelled.zip(encode(spelled.map { it.context }))
    val records = pairs.filter { (position, keys) -> keys.isNotEmpty() && keys != position.context.replace("'", "") }
        .map { (position, keys) -> record("fix", "pinyin", keys, position.key, position.value, position.position) }
    return Keyed(records, pairs.count { it.second.isEmpty() })
}

private fun ranks(operation: Operation): Boolean = !operation.deleted && when (operation.dictionary) {
    "pinyin" -> operation.weight >= 1
    in WUBI -> !operation.userInserted
    else -> false
}

private fun plain(field: String): Boolean = field.isNotEmpty() && !field.startsWith("#") && field.none { it < ' ' }

private fun clean(field: String): Boolean = field.none { it < ' ' || it in '\u007F'..'\u009F' }

private fun records(operations: List<Operation>, manual: Set<ManualWord>): List<String> =
    operations.filter { it.dictionary in DELETABLE }.mapNotNull {
        when {
            it.deleted -> record("delete", it.dictionary, it.key, it.value, it.updatedAt)

            !it.userInserted -> null

            it.dictionary == "pinyin" && it.weight < 1 -> null

            else -> {
                val origin = if (ManualWord(it.dictionary, it.key, it.value) in manual) "edited" else "added"
                record("entry", it.dictionary, it.key, it.value, ADDED_WEIGHT, 0, origin, 0)
            }
        }
    }

private fun fixed(position: Position, lexicon: Lexicon, currentWubi: String?): List<Fixed> {
    val (context, key, value, place) = position
    if (context.startsWith(ENGLISH_CONTEXT)) {
        val word = context.removePrefix(ENGLISH_CONTEXT)
        return listOf(Fixed(record("fix", "english", word, key, value, place), false))
    }
    val coded = letters(context) && letters(key)
    val tables = (currentWubi?.let(::listOf) ?: WUBI).filter { coded && lexicon.has(it, key, value) }
    val wubi = tables.map { Fixed(record("fix", it, context, key, value, place), false) }
    if (wubi.isNotEmpty() && (currentWubi != null || !lexicon.has("pinyin", key, value))) return wubi
    return wubi + Fixed(record("fix", "pinyin", context.replace("'", ""), key, value, place), true)
}

private fun letters(code: String): Boolean = code.isNotEmpty() && code.all { it in 'a'..'z' }
