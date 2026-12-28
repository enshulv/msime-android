package app.msime.android.services.voice

import app.msime.android.net.Cancellation
import app.msime.android.net.Carries
import app.msime.android.net.Decoded
import app.msime.android.net.Endpoint
import app.msime.android.net.NetBody
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.decode
import app.msime.android.settings.boundedJson
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONArray
import org.json.JSONObject

class PolishConfig(
    val provider: String,
    val endpoint: String,
    val model: String,
    val tokenKey: String,
    val thinking: String,
    val prompt: String
)

private const val THINKING_OFF = "disabled"
private val CLOSED_THOUGHT = Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)

private fun Endpoint.belongsTo(domain: String) = host == domain || host.endsWith(".$domain")

private fun Endpoint.isDeepSeek() = belongsTo("deepseek.com")

fun polishesWithDeepSeek(address: String): Boolean = Endpoint.userSupplied(address)?.isDeepSeek() == true

internal fun polishTimeoutMillis(endpoint: Endpoint, thinking: String): Long =
    if (endpoint.isDeepSeek() && thinking != THINKING_OFF) 30_000 else 3_000

private fun withoutThoughts(text: String): String = text.replace(CLOSED_THOUGHT, "").substringBefore("<think>").trim()

class ChatPolisher(private val config: PolishConfig, private val client: NetClient, private val background: Executor) :
    Polisher {
    override fun polish(text: String, done: (String) -> Unit): () -> Unit {
        val cancellation = Cancellation()
        val abandoned = AtomicBoolean()
        background.execute {
            val polished = ask(text, cancellation)
            if (!abandoned.get()) done(polished ?: text)
        }
        return {
            abandoned.set(true)
            cancellation.cancel()
        }
    }

    private fun ask(text: String, cancellation: Cancellation): String? {
        val endpoint = Endpoint.userSupplied(config.endpoint) ?: return null
        val millis = polishTimeoutMillis(endpoint, config.thinking)
        val request = NetRequest(
            feature = NetFeature.VOICE,
            provider = config.provider,
            endpoint = endpoint,
            timeouts = NetTimeouts(connectMillis = millis, idleMillis = null, totalMillis = millis),
            method = "POST",
            body = NetBody.Bytes(payload(endpoint, text).toByteArray(), "application/json"),
            secrets = bearer(config.tokenKey),
            carries = Carries.TEXT
        )
        val result = client.execute(request, cancellation) as? NetResult.Success ?: return null
        val content = result.decode { body ->
            JSONObject(
                boundedJson(body)
            ).getJSONArray("choices").getJSONObject(0).getJSONObject("message").opt("content") as? String
        }
        return (content as? Decoded.Value)?.let { withoutThoughts(it.value).ifEmpty { null } }
    }

    private fun payload(endpoint: Endpoint, text: String): String {
        fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)
        val body = JSONObject()
            .put("model", config.model)
            .put("stream", false)
            .put(
                "messages",
                JSONArray()
                    .put(message("system", config.prompt))
                    .put(message("user", "<asr_text>\n$text\n</asr_text>"))
            )
        if (endpoint.belongsTo("siliconflow.cn")) body.put("enable_thinking", false)
        if (endpoint.isDeepSeek()) {
            if (config.thinking == THINKING_OFF) {
                body.put("thinking", JSONObject().put("type", "disabled"))
            } else {
                body.put("thinking", JSONObject().put("type", "enabled")).put("reasoning_effort", config.thinking)
            }
        }
        return body.toString()
    }
}

sealed interface ModelList {
    data class Names(val names: List<String>) : ModelList

    data class Failed(val status: VoiceStatus) : ModelList
}

fun listModels(
    endpoint: String,
    tokenKey: String,
    provider: String,
    client: NetClient,
    cancellation: Cancellation = Cancellation()
): ModelList {
    val address = endpoint.trim()
    if (address.isEmpty()) return unlisted(VoiceProblem.ENDPOINT_MISSING)
    if (!address.endsWith(CHAT_PATH)) return unlisted(VoiceProblem.NO_MODEL_LIST)
    val models = Endpoint.userSupplied(address.removeSuffix(CHAT_PATH) + "/models")
        ?: return unlisted(VoiceProblem.ENDPOINT_MISSING)
    val request = NetRequest(
        feature = NetFeature.VOICE,
        provider = provider,
        endpoint = models,
        timeouts = NetTimeouts.TEST,
        responseLimit = NetRequest.MODEL_LIST_LIMIT,
        connectionTest = true,
        secrets = bearer(tokenKey)
    )
    return when (val result = client.execute(request, cancellation)) {
        is NetResult.Success -> modelNames(result)
        is NetResult.Failure -> ModelList.Failed(failureStatus(result))
        is NetResult.Refused -> ModelList.Failed(refusalStatus(result.reason))
        NetResult.Cancelled -> unlisted(VoiceProblem.UNREACHABLE)
    }
}

private fun unlisted(problem: VoiceProblem) = ModelList.Failed(VoiceStatus.Problem(problem))

private fun modelNames(result: NetResult.Success): ModelList {
    val names = result.decode { body ->
        val data = JSONObject(boundedJson(body)).getJSONArray("data")
        (0 until data.length()).map { data.getJSONObject(it).optString("id") }.filter { it.isNotEmpty() }.sorted()
    }
    return when (names) {
        is Decoded.Value -> ModelList.Names(names.value)
        is Decoded.Failed -> unlisted(VoiceProblem.BAD_RESPONSE)
    }
}

private const val CHAT_PATH = "/chat/completions"
