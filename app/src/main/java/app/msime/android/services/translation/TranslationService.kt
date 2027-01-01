package app.msime.android.services.translation

import app.msime.android.net.Endpoint
import app.msime.android.net.NetBody
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetTimeouts
import app.msime.android.net.SecretUse

class TranslationService(
    val id: String,
    val identity: String,
    val batchSize: Int,
    val requestMillis: Long,
    val budgetMillis: Long?,
    val stopOnFailure: Boolean,
    val request: (words: List<String>, from: String, to: String, timeouts: NetTimeouts) -> NetRequest?,
    val parse: (body: String, count: Int) -> List<String?>?
)

internal const val JSON_CONTENT_TYPE = "application/json; charset=utf-8"
internal const val FORM_CONTENT_TYPE = "application/x-www-form-urlencoded"

internal fun post(
    provider: String,
    endpoint: Endpoint,
    timeouts: NetTimeouts,
    body: String?,
    contentType: String,
    headers: List<Pair<String, String>> = emptyList(),
    secrets: SecretUse? = null
) = NetRequest(
    feature = NetFeature.TRANSLATION,
    provider = provider,
    endpoint = endpoint,
    timeouts = timeouts,
    method = "POST",
    headers = headers,
    body = body?.let { NetBody.Bytes(it.toByteArray(), contentType) },
    secrets = secrets
)

internal fun NetRequest.sentFor(feature: NetFeature) = NetRequest(
    feature = feature,
    provider = provider,
    endpoint = endpoint,
    timeouts = timeouts,
    method = method,
    headers = headers,
    body = body,
    secrets = secrets
)

internal fun identityOf(vararg parts: String): String = Signing.sha256(parts.joinToString("\n").toByteArray()).take(32)
