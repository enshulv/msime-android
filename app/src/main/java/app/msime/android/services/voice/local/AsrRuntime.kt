package app.msime.android.services.voice.local

import java.io.File

data class EndpointRules(
    val silenceWithoutText: Float = 2.4f,
    val silenceAfterText: Float = 1.0f,
    val longestSegment: Float = 20f
)

data class SentenceRules(val pause: Float = 0.5f, val shortestSpeech: Float = 0.25f, val longestSentence: Float = 28f)

data class LoadRequest(
    val model: LocalAsrModel,
    val directory: File,
    val vad: File?,
    val threads: Int,
    val language: String
)

interface StreamingDecoder : AutoCloseable {
    fun accept(samples: FloatArray)

    fun text(): String

    fun atEndpoint(): Boolean

    fun reset()

    fun finishInput()

    override fun close()
}

interface SpeechDetector : AutoCloseable {
    fun accept(window: FloatArray)

    fun speaking(): Boolean

    fun take(): FloatArray?

    fun flush()

    override fun close()
}

sealed interface LoadedModel : AutoCloseable {
    override fun close()
}

interface StreamingModel : LoadedModel {
    fun open(): StreamingDecoder
}

interface SentenceModel : LoadedModel {
    fun detector(): SpeechDetector

    fun decode(samples: FloatArray): String
}

interface AsrRuntime {
    fun load(request: LoadRequest): LoadedModel
}

fun interface InstalledModels {
    fun directory(resourceId: String): File?
}
