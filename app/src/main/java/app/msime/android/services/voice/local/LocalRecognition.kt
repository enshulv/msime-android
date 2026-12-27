package app.msime.android.services.voice.local

import app.msime.android.services.voice.Recognition
import app.msime.android.services.voice.RecognitionSink
import app.msime.android.services.voice.VoiceProblem
import app.msime.android.services.voice.VoiceStatus
import java.util.concurrent.Executor

private const val FULL_SCALE = 32768f

internal class LocalRecognition(
    private val sink: RecognitionSink,
    private val work: Executor,
    private val resident: ResidentModel?,
    private val request: () -> LoadRequest?
) : Recognition {
    @Volatile
    private var cancelled = false

    private var transcriber: Transcriber? = null
    private var holdsModel = false
    private var reported = ""

    init {
        work.execute { load() }
    }

    override fun feed(pcm: ByteArray) {
        val samples = samples(pcm)
        work.execute { decode { it.accept(samples) } }
    }

    override fun finish() {
        work.execute {
            decode {
                val text = it.finish()
                if (!cancelled) sink.final(text, false)
                end()
            }
        }
    }

    override fun cancel() {
        cancelled = true
        work.execute { end() }
    }

    private fun load() {
        if (cancelled) return
        runCatching {
            val wanted = checkNotNull(request())
            val models = checkNotNull(resident)
            val model = models.acquire(wanted)
            holdsModel = true
            transcriber = when (model) {
                is StreamingModel -> StreamingTranscriber(model.open())
                is SentenceModel -> SentenceTranscriber(model)
            }
        }.onFailure { fail(VoiceProblem.LOCAL_LOAD_FAILED) }
    }

    private fun decode(step: (Transcriber) -> Unit) {
        val running = transcriber ?: return
        if (cancelled) return
        runCatching {
            step(running)
            report(running)
        }.onFailure { fail(VoiceProblem.LOCAL_FAILED) }
    }

    private fun report(running: Transcriber) {
        if (transcriber == null || cancelled || running.text == reported) return
        reported = running.text
        sink.partial(reported)
    }

    private fun fail(problem: VoiceProblem) {
        if (!cancelled) sink.failed(VoiceStatus.Problem(problem))
        end()
    }

    private fun end() {
        val running = transcriber
        transcriber = null
        runCatching { running?.close() }
        if (!holdsModel) return
        holdsModel = false
        resident?.release()
    }
}

private fun samples(pcm: ByteArray): FloatArray = FloatArray(pcm.size / 2) { index ->
    val low = pcm[2 * index].toInt() and 0xFF
    val high = pcm[2 * index + 1].toInt() shl 8
    (high or low).toShort() / FULL_SCALE
}
