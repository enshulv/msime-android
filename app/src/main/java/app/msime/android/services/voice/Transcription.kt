package app.msime.android.services.voice

import app.msime.android.net.Cancellation
import app.msime.android.net.Decoded
import app.msime.android.net.Endpoint
import app.msime.android.net.FailureKind
import app.msime.android.net.NetBody
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.decode
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.boundedJson
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONObject

class TranscriptionConfig(
    val provider: AsrProvider,
    val endpoint: String,
    val model: String,
    val tokenKey: String,
    val language: String,
    val connectionTest: Boolean = false
)

class Transcription(
    private val config: TranscriptionConfig,
    private val client: NetClient,
    private val background: Executor,
    private val pause: (Cancellation, Long) -> Boolean = { cancellation, millis -> cancellation.pause(millis) }
) : Recognizer {
    override fun open(sink: RecognitionSink): Recognition {
        val audio = PcmBuffer()
        val cancellation = Cancellation()
        val abandoned = AtomicBoolean()
        val answers = object : RecognitionSink by sink {
            override fun final(text: String, incomplete: Boolean) {
                if (!abandoned.get()) sink.final(text, incomplete)
            }

            override fun failed(status: VoiceStatus) {
                if (!abandoned.get()) sink.failed(status)
            }
        }
        return object : Recognition {
            override fun feed(pcm: ByteArray) = audio.add(pcm)

            override fun finish() {
                val pcm = audio.contents()
                background.execute { upload(pcm, cancellation, answers) }
            }

            override fun cancel() {
                abandoned.set(true)
                cancellation.cancel()
            }
        }
    }

    private fun upload(pcm: ByteArray, cancellation: Cancellation, sink: RecognitionSink) {
        val endpoint = Endpoint.userSupplied(config.endpoint)
        if (endpoint == null) {
            sink.failed(VoiceStatus.Problem(VoiceProblem.ENDPOINT_MISSING))
            return
        }
        val request = request(endpoint, pcm)
        var result = client.execute(request, cancellation)
        if (config.provider == AsrProvider.SILICONFLOW && worthRetrying(result)) {
            if (!pause(cancellation, RETRY_MILLIS)) {
                sink.final("", false)
                return
            }
            result = client.execute(request, cancellation)
        }
        when (result) {
            is NetResult.Success -> answer(result, sink)
            is NetResult.Failure -> sink.failed(failureStatus(result))
            is NetResult.Refused -> sink.failed(refusalStatus(result.reason))
            NetResult.Cancelled -> sink.final("", false)
        }
    }

    private fun worthRetrying(result: NetResult): Boolean = result is NetResult.Failure &&
        (result.kind == FailureKind.UNREACHABLE || result.kind == FailureKind.TIMEOUT || (result.status ?: 0) >= 500)

    private fun answer(result: NetResult.Success, sink: RecognitionSink) {
        val decoded = result.decode { body ->
            val json = JSONObject(boundedJson(body))
            val fields = listOfNotNull(
                json.opt("text") as? String,
                json.opt("transcription") as? String,
                json.optJSONObject("result")?.opt("text") as? String
            )
            fields.firstOrNull { it.isNotBlank() } ?: fields.firstOrNull()
        }
        when (decoded) {
            is Decoded.Value -> sink.final(decoded.value.trim(), false)
            is Decoded.Failed -> sink.failed(VoiceStatus.Problem(VoiceProblem.BAD_RESPONSE))
        }
    }

    private fun request(endpoint: Endpoint, pcm: ByteArray): NetRequest {
        val boundary = "msime-" + UUID.randomUUID()
        val siliconflow = config.provider == AsrProvider.SILICONFLOW
        val body = ByteArrayOutputStream()
        fun part(headers: String, content: ByteArray) {
            body.write("--$boundary\r\nContent-Disposition: form-data; $headers\r\n\r\n".toByteArray())
            body.write(content)
            body.write("\r\n".toByteArray())
        }
        if (config.model.isNotEmpty()) part("name=\"model\"", config.model.toByteArray())
        val language = LANGUAGES[config.language]
        if (language != null && config.provider.takesLanguage) part("name=\"language\"", language.toByteArray())
        val audio = if (siliconflow) padded(pcm) else pcm
        part("name=\"file\"; filename=\"audio.wav\"\r\nContent-Type: audio/wav", wav(audio))
        body.write("--$boundary--\r\n".toByteArray())
        return NetRequest(
            feature = NetFeature.VOICE,
            provider = config.provider.id,
            endpoint = endpoint,
            timeouts = TIMEOUTS,
            method = "POST",
            body = NetBody.Bytes(body.toByteArray(), "multipart/form-data; boundary=$boundary"),
            connectionTest = config.connectionTest,
            secrets = bearer(config.tokenKey)
        )
    }

    private fun padded(pcm: ByteArray): ByteArray {
        val lead = BYTES_PER_SECOND / 5
        val result = ByteArray(maxOf(BYTES_PER_SECOND, pcm.size + 2 * lead))
        pcm.copyInto(result, lead)
        return result
    }

    private companion object {
        const val RETRY_MILLIS = 400L
        val TIMEOUTS = NetTimeouts(connectMillis = 15_000, idleMillis = null, totalMillis = 60_000)
        val LANGUAGES = mapOf("zh-cn" to "zh", "en" to "en")
    }
}
