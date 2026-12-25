package app.msime.android.handwriting

import java.io.File
import java.io.InputStream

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

data class ModelDownload(val url: String, val sha256: String, val bytes: Long, val source: String, val license: String)

fun interface ModelFetcher {
    fun fetch(url: String, target: File, received: (Long) -> Unit): Boolean
}

interface HandwritingModels {
    fun offer(language: HandwritingLanguage): ModelDownload? = null

    fun download(language: HandwritingLanguage, fetcher: ModelFetcher): Boolean = false

    fun import(language: HandwritingLanguage, input: InputStream): Boolean = false

    fun delete(language: HandwritingLanguage) {}

    fun sizeBytes(language: HandwritingLanguage): Long = 0

    fun licence(language: HandwritingLanguage): String? = null
}

interface HandwritingRecognizer {
    val abilities: RecognizerAbilities
    val models: HandwritingModels get() = object : HandwritingModels {}

    fun status(language: HandwritingLanguage): RecognizerStatus

    fun recognize(request: RecognitionRequest): Recognition

    fun release()
}
