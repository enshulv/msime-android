package app.msime.android.services.ai

data class AiCacheKey(
    val provider: String,
    val endpoint: String,
    val model: String,
    val thinking: String,
    val prompt: String,
    val syllables: List<String>,
    val context: String,
    val limit: Int,
    val pool: List<String>
)

class AiCache {
    private val answers = HashMap<AiCacheKey, String>()

    operator fun get(key: AiCacheKey): String? = answers[key]

    operator fun set(key: AiCacheKey, answer: String) {
        if (answers.size >= CAPACITY && key !in answers) answers.clear()
        answers[key] = answer
    }

    fun clear() = answers.clear()

    companion object {
        const val CAPACITY = 128
    }
}
