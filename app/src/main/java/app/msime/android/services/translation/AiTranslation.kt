package app.msime.android.services.translation

import app.msime.android.net.Endpoint
import app.msime.android.net.SecretUse
import app.msime.android.settings.boundedJson
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

data class AiTranslationTarget(
    val provider: String,
    val address: String,
    val headers: List<Pair<String, String>>,
    val body: Map<String, Any>,
    val secrets: SecretUse? = null
)

private val LIST_FIELDS = listOf("translations", "translation", "results", "data")
private val SINGLE_FIELDS = listOf("translation", "text", "result")

internal fun aiService(target: AiTranslationTarget): TranslationService? {
    val endpoint = Endpoint.userSupplied(target.address) ?: return null
    val contentType = target.headers.firstOrNull { it.first.equals("Content-Type", ignoreCase = true) }
    val headers = target.headers - listOfNotNull(contentType).toSet()
    val reasoning = "reasoning_effort" in target.body
    return TranslationService(
        id = "ai",
        identity = identityOf("ai", target.provider, endpoint.address, target.body["model"].toString()),
        batchSize = Int.MAX_VALUE,
        requestMillis = if (reasoning) 30_000 else 8_000,
        budgetMillis = null,
        stopOnFailure = false,
        request = { words, from, to, timeouts ->
            val task = "把用户给出的 JSON 数组里的每一条从${languageName(from)}翻译成${languageName(to)}。" +
                "只输出 {\"translations\":[…]}，长度和顺序与输入一致，翻不了的给空串，译文简短。"
            val messages = JSONArray()
                .put(chatMessage("system", task))
                .put(chatMessage("user", JSONArray(words).toString()))
            val body = JSONObject(target.body).put("messages", messages)
            post(
                target.provider,
                endpoint,
                timeouts,
                body.toString(),
                contentType?.second ?: JSON_CONTENT_TYPE,
                headers,
                target.secrets
            )
        },
        parse = { body, count -> parsed { aiAnswer(unfenced(chatContent(body)), count) } }
    )
}

private fun unfenced(content: String): String {
    val text = content.trim()
    if (!text.startsWith("```")) return text
    return text.substringAfter('\n', "").trimEnd().removeSuffix("```").trim()
}

private fun aiAnswer(text: String, count: Int): List<String?>? {
    if (!text.startsWith("{") && !text.startsWith("[")) {
        val lines = text.lines().filter { it.isNotBlank() }
        return lines.takeIf { it.size == count }
    }
    val tokener = JSONTokener(boundedJson(text))
    val value = tokener.nextValue()
    if (tokener.more()) return null
    val list = when (value) {
        is JSONArray -> value
        is JSONObject -> LIST_FIELDS.firstNotNullOfOrNull { value.optJSONArray(it) }
        else -> null
    }
    if (list != null) return if (list.length() == count) List(count) { list.opt(it) as? String } else null
    if (value !is JSONObject || count != 1) return null
    return SINGLE_FIELDS.firstNotNullOfOrNull { value.opt(it) as? String }?.let { listOf(it) }
}
