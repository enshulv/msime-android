package app.msime.android.services.voice

const val SAMPLE_RATE = 16_000
const val BYTES_PER_SECOND = SAMPLE_RATE * 2

enum class CaptureEnd { STOPPED, MUTED, FAILED }

interface CaptureSink {
    fun audio(pcm: ByteArray)

    fun ended(end: CaptureEnd)
}

interface Capture {
    fun stop()
}

interface Recorder {
    fun start(sink: CaptureSink): Capture?
}

interface RecognitionSink {
    fun partial(text: String)

    fun final(text: String, incomplete: Boolean)

    fun failed(status: VoiceStatus)
}

interface Recognition {
    fun feed(pcm: ByteArray)

    fun finish()

    fun cancel()
}

interface Recognizer {
    fun open(sink: RecognitionSink): Recognition
}

interface Polisher {
    fun polish(text: String, done: (String) -> Unit): () -> Unit
}

interface VoiceTarget {
    fun current(): Long?

    fun preedit(text: String): Boolean

    fun dropPreedit()

    fun keepPreedit()

    fun commit(text: String)
}

fun interface Scheduler {
    fun after(millis: Long, action: () -> Unit): () -> Unit
}

fun interface TextConverter {
    fun convert(text: String): String
}

enum class Cue { START, END }
