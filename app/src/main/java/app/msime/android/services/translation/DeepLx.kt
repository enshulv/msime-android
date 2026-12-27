package app.msime.android.services.translation

import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.SecretUse
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.boundedJson
import org.json.JSONArray
import org.json.JSONObject

private const val ADDRESS_LIMIT = 2048
private val ANSWER_FIELDS = listOf("data", "translation", "result")
private val NESTED_FIELDS = listOf("text", "translation", "data")

internal fun deepLx(address: String): TranslationService? {
    if (address.length > ADDRESS_LIMIT || address.any { it == '\r' || it == '\n' }) return null
    val endpoint = Endpoint.userSupplied(address) ?: return null
    return TranslationService(
        id = "custom",
        identity = identityOf("custom", endpoint.address),
        batchSize = 1,
        requestMillis = 2_500,
        budgetMillis = 6_000,
        stopOnFailure = false,
        request = { words, from, to, timeouts ->
            val body = JSONObject()
                .put("text", words.single())
                .put("source_lang", from.uppercase())
                .put("target_lang", to.uppercase())
            post("custom", endpoint, timeouts, body.toString(), JSON_CONTENT_TYPE, secrets = bearer())
        },
        parse = { body, _ -> parsed { deepLxAnswer(JSONObject(boundedJson(body)))?.let { listOf(it) } } }
    )
}

private fun bearer() = SecretUse(listOf(SecretKeys.CustomTranslationApiKey.KEY)) { values ->
    Attachment(listOfNotNull(values[0]?.let { "Authorization" to "Bearer $it" }))
}

private fun deepLxAnswer(reply: JSONObject): String? {
    if (reply.has("code") && reply.optString("code") != "200") return null
    return ANSWER_FIELDS.firstNotNullOfOrNull { textIn(reply.opt(it)) }
        ?: textIn(reply.optJSONArray("translations"))
}

private fun textIn(value: Any?): String? = when (value) {
    is String -> value
    is JSONObject -> NESTED_FIELDS.firstNotNullOfOrNull { textIn(value.opt(it)) }
    is JSONArray -> textIn(value.opt(0))
    else -> null
}
