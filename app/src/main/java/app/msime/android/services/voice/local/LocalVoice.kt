package app.msime.android.services.voice.local

import app.msime.android.resources.SPEECH_DETECTOR
import app.msime.android.resources.SPEECH_DETECTOR_FILE
import app.msime.android.services.voice.Recognition
import app.msime.android.services.voice.RecognitionSink
import app.msime.android.services.voice.Recognizer
import app.msime.android.services.voice.Scheduler
import app.msime.android.settings.LANGUAGE_AWARE_LOCAL_MODEL
import java.io.File
import java.util.concurrent.Executor

private const val MOST_THREADS = 4
private const val ENGLISH = "en"
private const val ANY_LANGUAGE = "auto"

class LocalVoice(
    runtime: AsrRuntime?,
    private val installed: InstalledModels,
    private val cores: Int,
    private val work: Executor,
    scheduler: Scheduler
) {
    private val resident = runtime?.let { ResidentModel(it, work, scheduler) }

    fun ready(model: LocalAsrModel): Boolean = resident != null && files(model) != null

    fun recognizer(model: LocalAsrModel, language: String): Recognizer = object : Recognizer {
        override fun open(sink: RecognitionSink): Recognition =
            LocalRecognition(sink, work, resident) { request(model, language) }
    }

    fun memoryTight() {
        work.execute { resident?.memoryTight() }
    }

    fun close() {
        work.execute { resident?.close() }
    }

    private fun request(model: LocalAsrModel, language: String): LoadRequest? {
        val (directory, vad) = files(model) ?: return null
        val spoken = if (model.id == LANGUAGE_AWARE_LOCAL_MODEL && language == ENGLISH) ENGLISH else ANY_LANGUAGE
        return LoadRequest(model, directory, vad, (cores / 2).coerceIn(1, MOST_THREADS), spoken)
    }

    private fun files(model: LocalAsrModel): Pair<File, File?>? {
        val directory = installed.directory(model.id) ?: return null
        if (model.kind == ModelKind.STREAMING) return directory to null
        val detector = installed.directory(SPEECH_DETECTOR) ?: return null
        return directory to File(detector, SPEECH_DETECTOR_FILE)
    }
}
