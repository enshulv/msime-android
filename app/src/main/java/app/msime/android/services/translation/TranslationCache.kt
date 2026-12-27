package app.msime.android.services.translation

import java.io.File
import java.io.IOException
import java.util.concurrent.Executor

data class TranslationKey(val identity: String, val target: String, val direction: Direction, val word: String)

class TranslationCache(
    private val file: File?,
    private val capacity: Int = 4096,
    private val io: Executor = Executor { it.run() }
) {
    private val memory = HashMap<TranslationKey, String>()
    private val stored: LinkedHashMap<TranslationKey, String> by lazy { load() }

    fun get(key: TranslationKey): String? = memory[key] ?: stored[key]

    fun put(key: TranslationKey, translation: String) {
        if (memory.size >= capacity && key !in memory) memory.clear()
        memory[key] = translation
        val target = file ?: return
        if (!outlivesTheProcess(key, translation)) return
        val rewrite = stored.size >= capacity && key !in stored
        if (rewrite) stored.clear()
        stored[key] = translation
        val line = line(key, translation)
        io.execute {
            try {
                target.parentFile?.mkdirs()
                if (rewrite) target.writeText(line) else target.appendText(line)
            } catch (ignored: IOException) {
            }
        }
    }

    private fun outlivesTheProcess(key: TranslationKey, translation: String): Boolean =
        key.target in PERSISTED_TARGETS &&
            translation.codePointCount(0, translation.length) <= PERSISTED_LENGTH &&
            !translation.equals(key.word, ignoreCase = true)

    private fun line(key: TranslationKey, translation: String): String =
        listOf(key.identity, key.target, code(key.direction), key.word, translation).joinToString("\t") + "\n"

    private fun load(): LinkedHashMap<TranslationKey, String> {
        val loaded = LinkedHashMap<TranslationKey, String>()
        val source = file ?: return loaded
        try {
            if (!source.exists()) return loaded
            source.forEachLine { line ->
                val fields = line.split('\t')
                val direction = Direction.values().firstOrNull { code(it) == fields.getOrNull(2) }
                if (fields.size != 5 || direction == null) return@forEachLine
                if (loaded.size >= capacity) loaded.clear()
                loaded[TranslationKey(fields[0], fields[1], direction, fields[3])] = fields[4]
            }
        } catch (ignored: IOException) {
        }
        return loaded
    }

    private fun code(direction: Direction) = if (direction == Direction.FROM_CHINESE) "C" else "E"

    companion object {
        const val FILE_NAME = "translation_cache.tsv"
        private const val PERSISTED_LENGTH = 32
        private val PERSISTED_TARGETS = setOf("en", "zh")
    }
}
