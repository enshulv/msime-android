package app.msime.android.services.translation

import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.SecretUse
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.boundedJson
import org.json.JSONArray
import org.json.JSONObject

private const val HOST = "tmt.tencentcloudapi.com"
private const val ACTION = "TextTranslateBatch"
private val KEYS = listOf(SecretKeys.TencentTmtSecretId.KEY, SecretKeys.TencentTmtSecretKey.KEY)

internal fun tencent(
    endpoint: Endpoint,
    region: String,
    account: (String) -> String?,
    epochMillis: () -> Long
): TranslationService? {
    if (KEYS.any { account(it) == null }) return null
    return TranslationService(
        id = "tencent",
        identity = identityOf("tencent"),
        batchSize = Int.MAX_VALUE,
        requestMillis = 2_000,
        budgetMillis = null,
        stopOnFailure = false,
        request = { words, from, to, timeouts ->
            val body = JSONObject()
                .put("Source", from)
                .put("Target", to)
                .put("ProjectId", 0)
                .put("SourceTextList", JSONArray(words))
                .toString()
            val headers = listOf(
                "X-TC-Action" to ACTION,
                "X-TC-Version" to "2018-03-21",
                "X-TC-Region" to region
            )
            post("tencent", endpoint, timeouts, body, TENCENT_CONTENT_TYPE, headers, signed(body, epochMillis))
        },
        parse = { body, count ->
            parsed {
                val list = JSONObject(boundedJson(body)).getJSONObject("Response").getJSONArray("TargetTextList")
                if (list.length() == count) List(count) { list.getString(it) } else null
            }
        }
    )
}

private fun signed(body: String, epochMillis: () -> Long) = SecretUse(KEYS) { values ->
    val secretId = values[0] ?: return@SecretUse null
    val secretKey = values[1] ?: return@SecretUse null
    val seconds = epochMillis() / 1000
    val authorization =
        Signing.tencentAuthorization(secretId, secretKey, HOST, ACTION, body.toByteArray(), seconds)
    Attachment(listOf("X-TC-Timestamp" to seconds.toString(), "Authorization" to authorization))
}
