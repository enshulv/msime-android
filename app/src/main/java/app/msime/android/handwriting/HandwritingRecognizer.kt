package app.msime.android.handwriting

enum class HandwritingLanguage(val tag: String) {
    SIMPLIFIED("zh-Hans"),
    ENGLISH("en");

    companion object {
        fun of(tag: String): HandwritingLanguage = entries.firstOrNull { it.tag == tag } ?: SIMPLIFIED
    }
}

data class RecognizerAbilities(
    val languages: Set<HandwritingLanguage>,
    val wholeLine: Boolean,
    val usesContext: Boolean
)

sealed interface RecognizerStatus {
    data object Ready : RecognizerStatus
    data object ModelMissing : RecognizerStatus
    data object ModelBroken : RecognizerStatus
    data object Unavailable : RecognizerStatus
    data class Downloading(val fraction: Float) : RecognizerStatus
}

data class RecognitionRequest(val ink: Ink, val language: HandwritingLanguage, val precedingText: String?)

sealed interface Recognition {
    data class Candidates(val texts: List<String>) : Recognition
    data object ModelBroken : Recognition
    data object TooManyStrokes : Recognition
    data object Failed : Recognition
}

data class ModelDownload(val bytes: Long, val source: Int, val license: Int)

interface HandwritingRecognizer {
    val abilities: RecognizerAbilities
    fun offer(language: HandwritingLanguage): ModelDownload? = null

    fun status(language: HandwritingLanguage): RecognizerStatus

    fun recognize(request: RecognitionRequest): Recognition

    fun release()
}
