package app.msime.android.packs

internal class Fields(private val table: Map<*, *>, private val path: String) {
    fun only(vararg keys: String) {
        val extra = table.keys.firstOrNull { it !in keys }
        if (extra != null) refuse(PackProblem.UNKNOWN_KEY, name(extra.toString()))
    }

    fun has(key: String): Boolean = table.containsKey(key)

    fun string(key: String): String = table[key] as? String ?: refuse(PackProblem.FIELD, name(key))

    fun text(key: String, mostBytes: Int): String =
        string(key).also { check(key, plain(it) && it.toByteArray().size <= mostBytes) }

    fun optionalText(key: String, mostBytes: Int): String? = if (has(key)) text(key, mostBytes) else null

    fun integer(key: String, range: LongRange): Long {
        val value = table[key] as? Long
        if (value == null || value !in range) refuse(PackProblem.FIELD, name(key))
        return value
    }

    fun table(key: String): Fields = Fields(table[key] as? Map<*, *> ?: refuse(PackProblem.FIELD, name(key)), name(key))

    fun tables(key: String, count: IntRange): List<Fields> {
        val rows = table[key] as? List<*> ?: refuse(PackProblem.FIELD, name(key))
        if (rows.size !in count) refuse(PackProblem.FIELD, name(key))
        return rows.mapIndexed { index, row ->
            Fields(row as? Map<*, *> ?: refuse(PackProblem.FIELD, name(key)), "${name(key)}[$index]")
        }
    }

    fun strings(key: String, count: IntRange): List<String> {
        val items = table[key] as? List<*> ?: refuse(PackProblem.FIELD, name(key))
        if (items.size !in count) refuse(PackProblem.FIELD, name(key))
        return items.map { it as? String ?: refuse(PackProblem.FIELD, name(key)) }
    }

    fun emptyListOrAbsent(key: String) {
        check(key, !has(key) || (table[key] as? List<*>)?.isEmpty() == true)
    }

    fun check(key: String, holds: Boolean) {
        if (!holds) refuse(PackProblem.FIELD, name(key))
    }

    fun name(key: String): String = if (path.isEmpty()) key else "$path.$key"
}

internal fun plain(text: String): Boolean = text.isNotBlank() && text.none { it.isISOControl() }
