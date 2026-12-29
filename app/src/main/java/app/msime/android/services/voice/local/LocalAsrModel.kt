package app.msime.android.services.voice.local

import app.msime.android.resources.SENSE_VOICE_MODEL
import app.msime.android.resources.SENSE_VOICE_MODEL_FILES
import app.msime.android.resources.SENTENCE_SPEECH_MODEL
import app.msime.android.resources.SENTENCE_SPEECH_MODEL_FILES
import app.msime.android.resources.STREAMING_SPEECH_MODEL
import app.msime.android.resources.STREAMING_SPEECH_MODEL_FILES

enum class ModelKind { STREAMING, SENTENCE }

enum class LocalAsrModel(val id: String, val kind: ModelKind, val files: List<String>) {
    STREAMING(STREAMING_SPEECH_MODEL, ModelKind.STREAMING, STREAMING_SPEECH_MODEL_FILES),
    OFFLINE(SENTENCE_SPEECH_MODEL, ModelKind.SENTENCE, SENTENCE_SPEECH_MODEL_FILES),
    SENSE_VOICE(SENSE_VOICE_MODEL, ModelKind.SENTENCE, SENSE_VOICE_MODEL_FILES);

    val needsDetector: Boolean get() = kind == ModelKind.SENTENCE

    companion object {
        fun of(id: String): LocalAsrModel = values().firstOrNull { it.id == id } ?: STREAMING
    }
}
