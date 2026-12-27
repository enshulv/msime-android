package app.msime.android.services.translation

import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.NetBody
import app.msime.android.net.SecretUse
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.boundedJson
import java.time.Instant
import org.json.JSONObject

internal fun aliyun(
    endpoint: Endpoint,
    account: (String) -> String?,
    epochMillis: () -> Long,
    nonce: () -> String
): TranslationService? {
    val keyId = account(SecretKeys.AliyunMtSecretId.KEY) ?: return null
    if (account(SecretKeys.AliyunMtSecretKey.KEY) == null) return null
    return TranslationService(
        id = "aliyun",
        identity = identityOf("aliyun", keyId),
        batchSize = 50,
        requestMillis = 2_500,
        budgetMillis = 6_000,
        stopOnFailure = true,
        request = { words, from, to, timeouts ->
            val source = JSONObject()
            words.forEachIndexed { index, word -> source.put(index.toString(), word) }
            val params = mapOf(
                "Action" to "GetBatchTranslate",
                "Version" to "2018-10-12",
                "Format" to "JSON",
                "ApiType" to "translate_standard",
                "Scene" to "general",
                "FormatType" to "text",
                "SourceLanguage" to from,
                "TargetLanguage" to to,
                "SourceText" to source.toString(),
                "SignatureMethod" to "HMAC-SHA1",
                "SignatureVersion" to "1.0"
            )
            val secrets = signed(params, epochMillis, nonce)
            post("aliyun", endpoint, timeouts, null, FORM_CONTENT_TYPE, secrets = secrets)
        },
        parse = { body, count -> parsed { aliyunAnswer(JSONObject(boundedJson(body)), count) } }
    )
}

private fun signed(params: Map<String, String>, epochMillis: () -> Long, nonce: () -> String) =
    SecretUse(listOf(SecretKeys.AliyunMtSecretId.KEY, SecretKeys.AliyunMtSecretKey.KEY)) { values ->
        val keyId = values[0] ?: return@SecretUse null
        val keySecret = values[1] ?: return@SecretUse null
        val complete = params + mapOf(
            "AccessKeyId" to keyId,
            "SignatureNonce" to nonce(),
            "Timestamp" to Instant.ofEpochSecond(epochMillis() / 1000).toString()
        )
        val form = complete + ("Signature" to Signing.aliyunSignature(complete, keySecret))
        Attachment(body = NetBody.Bytes(Signing.formEncode(form).toByteArray(), FORM_CONTENT_TYPE))
    }

private fun aliyunAnswer(reply: JSONObject, count: Int): List<String?>? {
    if (reply.optString("Code") != "200") return null
    val entries = reply.getJSONArray("TranslatedList")
    val translations = MutableList<String?>(count) { null }
    for (position in 0 until entries.length()) {
        val entry = entries.getJSONObject(position)
        val index = entry.optString("index").toIntOrNull() ?: continue
        if (index in translations.indices && entry.optString("code") == "200") {
            translations[index] = entry.optString("translated")
        }
    }
    return translations
}
