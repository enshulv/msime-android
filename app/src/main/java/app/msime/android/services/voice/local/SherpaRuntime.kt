package app.msime.android.services.voice.local

import app.msime.android.services.voice.SAMPLE_RATE
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File

class SherpaRuntime : AsrRuntime {
    override fun load(request: LoadRequest): LoadedModel {
        val files = request.model.files.map { File(request.directory, it) }
        require(files.all { it.isFile }) { "model files are missing" }
        val paths = files.map { it.path }
        return when (request.model.kind) {
            ModelKind.STREAMING -> SherpaStreamingModel(request, paths)
            ModelKind.SENTENCE -> SherpaSentenceModel(request, paths)
        }
    }
}

private class SherpaStreamingModel(request: LoadRequest, paths: List<String>) : StreamingModel {
    private val recognizer: OnlineRecognizer

    init {
        val (encoder, decoder, joiner, tokens) = paths
        val rules = EndpointRules()
        recognizer = OnlineRecognizer(
            config = OnlineRecognizerConfig(
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(encoder, decoder, joiner),
                    tokens = tokens,
                    numThreads = request.threads
                ),
                endpointConfig = EndpointConfig(
                    EndpointRule(false, rules.silenceWithoutText, 0f),
                    EndpointRule(true, rules.silenceAfterText, 0f),
                    EndpointRule(false, 0f, rules.longestSegment)
                )
            )
        )
    }

    override fun open(): StreamingDecoder = SherpaStreamingDecoder(recognizer, recognizer.createStream())

    override fun close() = recognizer.release()
}

private class SherpaStreamingDecoder(private val recognizer: OnlineRecognizer, private val stream: OnlineStream) :
    StreamingDecoder {
    override fun accept(samples: FloatArray) {
        stream.acceptWaveform(samples, SAMPLE_RATE)
        drain()
    }

    override fun text(): String = recognizer.getResult(stream).text

    override fun atEndpoint(): Boolean = recognizer.isEndpoint(stream)

    override fun reset() = recognizer.reset(stream)

    override fun finishInput() {
        stream.inputFinished()
        drain()
    }

    override fun close() = stream.release()

    private fun drain() {
        while (recognizer.isReady(stream)) recognizer.decode(stream)
    }
}

private class SherpaSentenceModel(request: LoadRequest, paths: List<String>) : SentenceModel {
    private val detectorPath = checkNotNull(request.vad?.takeIf { it.isFile }).path
    private val recognizer = OfflineRecognizer(config = offlineConfig(request, paths))

    override fun detector(): SpeechDetector = SherpaDetector(detectorPath)

    override fun decode(samples: FloatArray): String {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(samples, SAMPLE_RATE)
            recognizer.decode(stream)
            return recognizer.getResult(stream).text
        } finally {
            stream.release()
        }
    }

    override fun close() = recognizer.release()
}

private fun offlineConfig(request: LoadRequest, paths: List<String>): OfflineRecognizerConfig {
    val tokens = paths.last()
    val model = if (request.model == LocalAsrModel.SENSE_VOICE) {
        OfflineModelConfig(
            senseVoice = OfflineSenseVoiceModelConfig(paths.first(), request.language),
            tokens = tokens,
            numThreads = request.threads
        )
    } else {
        val (encoder, decoder, joiner) = paths
        OfflineModelConfig(
            transducer = OfflineTransducerModelConfig(encoder, decoder, joiner),
            tokens = tokens,
            numThreads = request.threads
        )
    }
    return OfflineRecognizerConfig(modelConfig = model)
}

private class SherpaDetector(path: String) : SpeechDetector {
    private val vad: Vad

    init {
        val rules = SentenceRules()
        val silero = SileroVadModelConfig(
            model = path,
            minSilenceDuration = rules.pause,
            minSpeechDuration = rules.shortestSpeech,
            maxSpeechDuration = rules.longestSentence
        )
        vad = Vad(config = VadModelConfig(sileroVadModelConfig = silero, sampleRate = SAMPLE_RATE))
    }

    override fun accept(window: FloatArray) = vad.acceptWaveform(window)

    override fun speaking(): Boolean = vad.isSpeechDetected()

    override fun take(): FloatArray? {
        if (vad.empty()) return null
        val samples = vad.front().samples
        vad.pop()
        return samples
    }

    override fun flush() = vad.flush()

    override fun close() = vad.release()
}
