package app.msime.android.services.ai

import app.msime.android.net.Decoded
import app.msime.android.net.Endpoint
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.decode
import app.msime.android.settings.boundedJson
import org.json.JSONObject

object AiActions {
    fun modelsRequest(target: ProviderTarget): NetRequest {
        val address = target.endpoint.address
        val path = address.substringBefore('?')
        val query = address.substring(path.length)
        val models = path.removeSuffix("/chat/completions") + "/models" + query
        return NetRequest(
            feature = NetFeature.AI,
            provider = target.id,
            endpoint = requireNotNull(Endpoint.userSupplied(models)),
            timeouts = NetTimeouts.TEST,
            headers = target.headers,
            responseLimit = NetRequest.MODEL_LIST_LIMIT,
            connectionTest = true,
            secrets = target.secrets
        )
    }

    fun parseModels(body: String): List<String>? {
        val data = JSONObject(boundedJson(body)).optJSONArray("data") ?: return null
        return (0 until data.length())
            .mapNotNull { data.optJSONObject(it)?.opt("id") as? String }
            .ifEmpty { null }
    }

    fun testRequest(target: ProviderTarget, options: AiOptions): NetRequest = if (target.id == JEV) {
        JevProtocol.request(
            target,
            SAMPLE_POOL,
            SAMPLE_SYLLABLES,
            "",
            NetTimeouts.TEST,
            NetRequest.TEST_LIMIT,
            connectionTest = true
        )
    } else {
        ChatProtocol.request(
            target,
            options,
            SAMPLE_SYLLABLES,
            "",
            NetTimeouts.TEST,
            NetRequest.TEST_LIMIT,
            connectionTest = true
        )
    }

    fun testPassed(target: ProviderTarget, result: NetResult.Success): Boolean = result.decode { body ->
        if (target.id == JEV) JevProtocol.parse(body, SAMPLE_POOL) else ChatProtocol.parse(body)
    } is Decoded.Value

    private val SAMPLE_SYLLABLES = listOf("ni", "hao")
    private val SAMPLE_POOL = listOf("你好", "拟好")
}
