package app.msime.android.services.voice.local

import app.msime.android.services.voice.RecognitionSink
import app.msime.android.services.voice.SAMPLE_RATE
import app.msime.android.services.voice.VoiceStatus
import java.io.File
import java.util.concurrent.Executor

class QueuedExecutor : Executor {
    private val tasks = ArrayDeque<Runnable>()

    override fun execute(command: Runnable) {
        tasks.add(command)
    }

    fun run() {
        while (tasks.isNotEmpty()) tasks.removeFirst().run()
    }
}

class CollectingSink : RecognitionSink {
    val partials = mutableListOf<String>()
    val finals = mutableListOf<String>()
    val failures = mutableListOf<VoiceStatus>()

    override fun partial(text: String) {
        partials.add(text)
    }

    override fun final(text: String, incomplete: Boolean) {
        finals.add(text)
    }

    override fun failed(status: VoiceStatus) {
        failures.add(status)
    }
}

class ScriptedDecoder : StreamingDecoder {
    var heard = 0
    var now = ""
    var endpoint = false
    var resets = 0
    var finished = false
    var closed = false
    var broken = false

    override fun accept(samples: FloatArray) {
        check(!broken) { "decoder broke" }
        heard += samples.size
    }

    override fun text(): String = now

    override fun atEndpoint(): Boolean = endpoint

    override fun reset() {
        resets++
        now = ""
        endpoint = false
    }

    override fun finishInput() {
        finished = true
    }

    override fun close() {
        closed = true
    }
}

class FakeStreamingModel : StreamingModel {
    val decoders = mutableListOf<ScriptedDecoder>()
    val last: ScriptedDecoder get() = decoders.last()
    var closed = false

    override fun open(): StreamingDecoder = ScriptedDecoder().also { decoders.add(it) }

    override fun close() {
        closed = true
    }
}

class ScriptedDetector : SpeechDetector {
    var voiced = false
    val ready = ArrayDeque<FloatArray>()
    var onFlush: FloatArray? = null
    var windows = mutableListOf<Int>()
    var closed = false

    override fun accept(window: FloatArray) {
        windows.add(window.size)
    }

    override fun speaking(): Boolean = voiced

    override fun take(): FloatArray? = ready.removeFirstOrNull()

    override fun flush() {
        onFlush?.let(ready::add)
        onFlush = null
    }

    override fun close() {
        closed = true
    }
}

class FakeSentenceModel : SentenceModel {
    val detectors = mutableListOf<ScriptedDetector>()
    val last: ScriptedDetector get() = detectors.last()
    val decoded = mutableListOf<Int>()
    var answer: (FloatArray) -> String = { "句子。" }
    var closed = false

    override fun detector(): SpeechDetector = ScriptedDetector().also { detectors.add(it) }

    override fun decode(samples: FloatArray): String {
        decoded.add(samples.size)
        return answer(samples)
    }

    override fun close() {
        closed = true
    }
}

class FakeRuntime : AsrRuntime {
    val requests = mutableListOf<LoadRequest>()
    val models = mutableListOf<LoadedModel>()
    var broken = false

    override fun load(request: LoadRequest): LoadedModel {
        check(!broken) { "cannot load" }
        requests.add(request)
        val model = if (request.model.kind == ModelKind.STREAMING) FakeStreamingModel() else FakeSentenceModel()
        models.add(model)
        return model
    }
}

class FakeInstalled(vararg ids: String) : InstalledModels {
    val present = ids.toMutableSet()

    override fun directory(resourceId: String): File? = if (resourceId in present) File("models", resourceId) else null
}

fun pcm(seconds: Double): ByteArray = ByteArray((seconds * SAMPLE_RATE).toInt() * 2)

fun samples(seconds: Double): FloatArray = FloatArray((seconds * SAMPLE_RATE).toInt())
