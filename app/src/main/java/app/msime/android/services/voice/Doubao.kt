package app.msime.android.services.voice

import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.FailureKind
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetSocket
import app.msime.android.net.NetSocketListener
import app.msime.android.net.NetTimeouts
import app.msime.android.net.SecretUse
import java.io.ByteArrayOutputStream
import java.util.UUID
import org.json.JSONObject

class DoubaoConfig(
    val endpoint: String,
    val tokenKey: String,
    val appKey: String,
    val hasAppId: Boolean,
    val authMode: String?,
    val resourceId: String,
    val itn: Boolean,
    val punctuation: Boolean,
    val smoothing: Boolean,
    val secondPass: Boolean,
    val boostingTable: String,
    val connectionTest: Boolean = false
) {
    val legacy: Boolean get() = authMode == "legacy" || (authMode.isNullOrEmpty() && hasAppId)
}

private const val CHUNK_BYTES = BYTES_PER_SECOND / 5
private const val RECEIVE_MILLIS = 30_000L
private const val CONNECT_MILLIS = 10_000L
private val CREDENTIAL_KINDS = setOf(FailureKind.CREDENTIAL_ORIGIN, FailureKind.CREDENTIAL_MISSING)

class Doubao(private val config: DoubaoConfig, private val client: NetClient, private val scheduler: Scheduler) :
    Recognizer {
    override fun open(sink: RecognitionSink): Recognition = Stream(sink).also { it.connect() }

    private inner class Stream(private val sink: RecognitionSink) :
        Recognition,
        NetSocketListener {
        private var socket: NetSocket? = null
        private val pending = ByteArrayOutputStream()
        private var sequence = 1
        private var heard = ""
        private var finished = false
        private var over = false
        private var cancelTimer: (() -> Unit)? = null

        fun connect() {
            val endpoint = Endpoint.userSupplied(config.endpoint)
            if (endpoint == null) {
                fail(VoiceStatus.Problem(VoiceProblem.ENDPOINT_MISSING))
                return
            }
            val opened = client.open(request(endpoint), this)
            opened.send(DoubaoFrames.request(sequence, description()))
            socket = opened
        }

        override fun feed(pcm: ByteArray) {
            if (over || finished) return
            pending.write(pcm)
            if (pending.size() < CHUNK_BYTES) return
            val buffered = pending.toByteArray()
            var start = 0
            while (buffered.size - start >= CHUNK_BYTES) {
                socket?.send(DoubaoFrames.audio(++sequence, buffered.copyOfRange(start, start + CHUNK_BYTES)))
                start += CHUNK_BYTES
            }
            pending.reset()
            pending.write(buffered, start, buffered.size - start)
        }

        override fun finish() {
            if (over || finished) return
            finished = true
            socket?.send(DoubaoFrames.lastAudio(++sequence, pending.toByteArray()))
            awaitReply()
        }

        override fun cancel() {
            end()
        }

        override fun message(bytes: ByteArray) {
            if (over) return
            when (val reply = DoubaoFrames.parse(bytes)) {
                is DoubaoReply.Result -> hear(reply)
                is DoubaoReply.Error -> fail(VoiceStatus.Failed("Doubao ${reply.code}"))
                DoubaoReply.Ignored -> Unit
            }
        }

        override fun text(message: String) = lost(VoiceStatus.Failed("Doubao text"))

        override fun closed() = lost(unreachable())

        override fun failed(result: NetResult) {
            when {
                result is NetResult.Refused -> fail(refusalStatus(result.reason))
                result is NetResult.Failure && result.kind in CREDENTIAL_KINDS -> fail(failureStatus(result))
                else -> lost(unreachable())
            }
        }

        private fun hear(reply: DoubaoReply.Result) {
            if (reply.text.isNotEmpty()) heard = reply.text
            if (reply.last) {
                end()
                sink.final(heard, false)
                return
            }
            if (finished) awaitReply()
            if (reply.text.isNotEmpty()) sink.partial(reply.text)
        }

        private fun unreachable() = VoiceStatus.Problem(
            if (config.legacy) VoiceProblem.DOUBAO_LEGACY_REJECTED else VoiceProblem.DOUBAO_KEY_REJECTED
        )

        private fun lost(status: VoiceStatus) {
            if (over) return
            if (heard.isBlank()) {
                fail(status)
            } else {
                end()
                sink.final(heard, true)
            }
        }

        private fun fail(status: VoiceStatus) {
            if (over) return
            end()
            sink.failed(status)
        }

        private fun end() {
            over = true
            cancelTimer?.invoke()
            cancelTimer = null
            socket?.close()
        }

        private fun awaitReply() {
            cancelTimer?.invoke()
            cancelTimer = scheduler.after(RECEIVE_MILLIS) { lost(VoiceStatus.Problem(VoiceProblem.TIMED_OUT)) }
        }
    }

    private fun request(endpoint: Endpoint): NetRequest = NetRequest(
        feature = NetFeature.VOICE,
        provider = "doubao",
        endpoint = endpoint,
        timeouts = NetTimeouts(connectMillis = CONNECT_MILLIS, idleMillis = null, totalMillis = null),
        headers = listOf(
            "X-Api-Resource-Id" to config.resourceId,
            "X-Api-Request-Id" to UUID.randomUUID().toString()
        ),
        connectionTest = config.connectionTest,
        secrets = secrets()
    )

    private fun secrets(): SecretUse {
        if (!config.legacy) {
            return SecretUse(listOf(config.tokenKey)) { (token) ->
                token?.let { Attachment(headers = listOf("X-Api-Key" to it)) }
            }
        }
        return SecretUse(listOf(config.appKey, config.tokenKey)) { (appId, token) ->
            if (appId == null || token == null) {
                null
            } else {
                Attachment(headers = listOf("X-Api-App-Key" to appId, "X-Api-Access-Key" to token))
            }
        }
    }

    private fun description(): String {
        val request = JSONObject()
            .put("model_name", "bigmodel")
            .put("enable_itn", config.itn)
            .put("enable_punc", config.punctuation)
            .put("enable_ddc", config.smoothing)
            .put("show_utterances", false)
            .put("result_type", "full")
            .put("end_window_size", 800)
            .put("force_to_speech_time", 1000)
        if (config.secondPass && config.endpoint.trim().trimEnd('/').endsWith("bigmodel_async")) {
            request.put("enable_nonstream", true)
        }
        if (config.boostingTable.isNotEmpty()) {
            request.put("corpus", JSONObject().put("boosting_table_id", config.boostingTable))
        }
        val audio = JSONObject().put("format", "pcm").put("codec", "raw").put("rate", SAMPLE_RATE)
            .put("bits", 16).put("channel", 1)
        return JSONObject()
            .put("user", JSONObject().put("uid", "msime-android"))
            .put("audio", audio)
            .put("request", request)
            .toString()
    }
}

fun probeRecognizer(recognizer: Recognizer, done: (VoiceStatus?) -> Unit): Recognition {
    val recognition = recognizer.open(object : RecognitionSink {
        override fun partial(text: String) = Unit

        override fun final(text: String, incomplete: Boolean) = done(null)

        override fun failed(status: VoiceStatus) = done(status)
    })
    recognition.feed(ByteArray(BYTES_PER_SECOND))
    recognition.finish()
    return recognition
}
