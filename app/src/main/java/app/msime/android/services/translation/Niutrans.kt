package app.msime.android.services.translation

import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.NetBody
import app.msime.android.net.SecretUse
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.boundedJson
import org.json.JSONObject

internal fun niutrans(endpoint: Endpoint, account: (String) -> String?, epochMillis: () -> Long): TranslationService? {
    val appId = account(SecretKeys.NiutransAppId.KEY) ?: return null
    if (account(SecretKeys.NiutransApikey.KEY) == null) return null
    return TranslationService(
        id = "niutrans",
        identity = identityOf("niutrans", appId),
        batchSize = 1,
        requestMillis = 2_500,
        budgetMillis = 6_000,
        stopOnFailure = false,
        request = { words, from, to, timeouts ->
            val secrets = signed(mapOf("from" to from, "to" to to, "srcText" to words.single()), epochMillis)
            post("niutrans", endpoint, timeouts, null, FORM_CONTENT_TYPE, secrets = secrets)
        },
        parse = { body, _ -> parsed { listOf(JSONObject(boundedJson(body)).getString("tgtText")) } }
    )
}

private fun signed(params: Map<String, String>, epochMillis: () -> Long) =
    SecretUse(listOf(SecretKeys.NiutransAppId.KEY, SecretKeys.NiutransApikey.KEY)) { values ->
        val appId = values[0] ?: return@SecretUse null
        val apiKey = values[1] ?: return@SecretUse null
        val complete = params + mapOf("appId" to appId, "timestamp" to epochMillis().toString())
        val form = complete + ("authStr" to Signing.niutransAuth(apiKey, complete))
        Attachment(body = NetBody.Bytes(Signing.formEncode(form).toByteArray(), FORM_CONTENT_TYPE))
    }
