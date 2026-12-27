package app.msime.android.services.ai

import app.msime.android.net.NetBody
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetTimeouts
import app.msime.android.settings.boundedJson
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

object ChatProtocol {
    fun request(
        target: ProviderTarget,
        options: AiOptions,
        syllables: List<String>,
        context: String,
        timeouts: NetTimeouts = if (reasons(target, options)) NetTimeouts.AI_REASONING else NetTimeouts.AI,
        responseLimit: Long = NetRequest.DEFAULT_LIMIT,
        connectionTest: Boolean = false
    ): NetRequest {
        val user = JSONObject()
            .put("segmented_pinyin", JSONArray(syllables))
            .put("context", context)
            .put("candidate_limit", options.limit)
        val messages = JSONArray()
            .put(message("system", options.prompt))
            .put(message("user", user.toString()))
        val body = JSONObject(fields(target, options)).put("messages", messages)
        return NetRequest(
            feature = NetFeature.AI,
            provider = target.id,
            endpoint = target.endpoint,
            timeouts = timeouts,
            method = "POST",
            headers = target.headers,
            body = NetBody.Bytes(body.toString().toByteArray(), "application/json; charset=utf-8"),
            responseLimit = responseLimit,
            connectionTest = connectionTest,
            secrets = target.secrets
        )
    }

    fun parse(response: String): String? {
        val root = responseObject(response) ?: return null
        val content = root.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.opt("content")
        return (content as? String)?.let(::candidate)
    }

    internal fun responseObject(response: String): JSONObject? {
        val document = JSONTokener(boundedJson(response)).nextValue()
        if (document is String) throw JSONException("not JSON")
        return document as? JSONObject
    }

    internal fun translationFields(target: ProviderTarget, options: AiOptions): Map<String, Any> = buildMap {
        put("model", target.model)
        put("stream", false)
        if (isOpenAiReasoning(target)) put("reasoning_effort", "low") else put("temperature", 0)
        jsonFormat(target, options)?.let { put("response_format", it) }
        if (hostIsOf(target, "deepseek.com")) put("thinking", mapOf("type" to "disabled"))
    }

    private fun fields(target: ProviderTarget, options: AiOptions): Map<String, Any> = buildMap {
        val openAi = isOpenAiReasoning(target)
        val deepSeek = hostIsOf(target, "deepseek.com")
        put("model", target.model)
        put("stream", false)
        if (!openAi) put("temperature", 0.2)
        put(
            if (target.id == "openai") "max_completion_tokens" else "max_tokens",
            if (reasons(target, options)) REASONING_OUTPUT else OUTPUT
        )
        if (openAi) put("reasoning_effort", "low")
        if (deepSeek) {
            val off = options.thinking == "disabled"
            put("thinking", mapOf("type" to if (off) "disabled" else "enabled"))
            if (!off) put("reasoning_effort", options.thinking)
        }
        if (hostIsOf(target, "siliconflow.cn")) put("enable_thinking", false)
        jsonFormat(target, options)?.let { put("response_format", it) }
    }

    private fun jsonFormat(target: ProviderTarget, options: AiOptions): Map<String, String>? {
        val wanted = when (options.jsonMode) {
            "force" -> true
            "off" -> false
            else -> hostIsOf(target, "openai.com") || hostIsOf(target, "deepseek.com")
        }
        return mapOf("type" to "json_object").takeIf { wanted }
    }

    private fun reasons(target: ProviderTarget, options: AiOptions) =
        isOpenAiReasoning(target) || (options.thinking != "disabled" && hostIsOf(target, "deepseek.com"))

    private fun isOpenAiReasoning(target: ProviderTarget) =
        target.id == "openai" && REASONING_MODEL.containsMatchIn(target.model.lowercase())

    private fun hostIsOf(target: ProviderTarget, domain: String): Boolean {
        val host = target.endpoint.host
        return host == domain || host.endsWith(".$domain")
    }

    private fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)

    private fun candidate(content: String): String? {
        val tokens = JSONTokener(boundedJson(withoutThinking(content)))
        return try {
            val root = tokens.nextValue() as? JSONObject
            if (tokens.nextClean() != 0.toChar()) return null
            (root?.optJSONArray("candidates")?.optJSONObject(0)?.opt("text") as? String)?.ifEmpty { null }
        } catch (e: JSONException) {
            null
        }
    }

    private fun withoutThinking(content: String): String =
        content.replace(CLOSED_THINKING, "").substringBefore("<think>").trimStart()

    private const val OUTPUT = 512
    private const val REASONING_OUTPUT = 8192
    private val CLOSED_THINKING = Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)
    private val REASONING_MODEL = Regex("^(gpt-[56]($|[-.])|o[1-9]-)")
}
