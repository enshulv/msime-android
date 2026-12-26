package app.msime.android.services.translation

import java.util.concurrent.Executor

fun interface TableSource {
    fun read(word: String, limit: Int): List<String>?
}

class DeferredTable(
    private val source: TableSource,
    private val background: Executor,
    private val main: Executor,
    private val arrived: () -> Unit
) : WordTable {
    private data class Asked(val word: String, val limit: Int)

    private val known = object : LinkedHashMap<Asked, List<String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Asked, List<String>>?) = size > REMEMBERED
    }
    private val asked = HashSet<Asked>()
    private val unopened = HashSet<Asked>()
    private var generation = 0

    override fun lookup(word: String, limit: Int): List<String>? {
        val key = Asked(word, limit)
        known[key]?.let { return it }
        if (asked.add(key)) read(key, generation)
        return if (key in unopened) emptyList() else null
    }

    fun forget() {
        generation++
        known.clear()
        asked.clear()
        unopened.clear()
    }

    private fun read(key: Asked, since: Int) = background.execute {
        val found = source.read(key.word, key.limit)
        main.execute {
            if (since != generation) return@execute
            asked.remove(key)
            if (found == null) {
                if (unopened.add(key)) arrived()
                return@execute
            }
            unopened.remove(key)
            known[key] = found
            arrived()
        }
    }

    private companion object {
        const val REMEMBERED = 512
    }
}
