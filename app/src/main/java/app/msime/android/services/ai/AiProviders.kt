package app.msime.android.services.ai

import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.SecretUse
import app.msime.android.net.save
import app.msime.android.services.AiEndpoints
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import org.json.JSONObject

enum class TokenRule { REQUIRED, NONE, OPTIONAL, REQUIRED_WHEN_OFFICIAL }

class AiProvider(val id: String, val endpoint: String, val model: String, val token: TokenRule)

const val JEV = "jev"

private fun provider(id: String, model: String, token: TokenRule) =
    AiProvider(id, AiEndpoints.defaults.getValue(id), model, token)

private fun required(id: String, model: String) = provider(id, model, TokenRule.REQUIRED)

val BUILT_IN_PROVIDERS = listOf(
    required("deepseek", "deepseek-v4-flash"),
    required("openai", "gpt-4o-mini"),
    required("siliconflow", "Qwen/Qwen3-8B"),
    required("groq", "qwen/qwen3.8-27b"),
    required("minimax", "MiniMax-M3.1-Flash-Preview"),
    required("moonshot", "kimi-k2-0905-preview"),
    required("zhipu", "glm-4-flash"),
    required("dashscope", "qwen-plus"),
    required("volcengine", "doubao-seed-1.6-flash"),
    required("openrouter", "openrouter/auto"),
    provider("ollama", "", TokenRule.NONE),
    provider("custom", "", TokenRule.OPTIONAL),
    provider(JEV, "jev-1.13.0", TokenRule.REQUIRED_WHEN_OFFICIAL)
)

class CustomProvider(val id: String, val name: String)

class ProviderTarget(val id: String, val endpoint: Endpoint, val model: String, private val credential: String?) {
    val headers: List<Pair<String, String>> = listOf("Content-Type" to "application/json; charset=utf-8")

    val secrets: SecretUse? = credential?.let { id ->
        SecretUse(listOf(id)) { values ->
            values.single()?.let { Attachment(headers = listOf("Authorization" to "Bearer $it")) }
        }
    }

    val authorized: Boolean
        get() = credential != null

    override fun toString() = "ProviderTarget($id)"
}

class AiTarget(
    val provider: String,
    val address: String,
    val headers: List<Pair<String, String>>,
    val body: Map<String, Any>,
    val secrets: SecretUse?
) {
    override fun toString() = "AiTarget($provider)"
}

class AiProviders(private val settings: SettingsStore, private val credentials: CredentialEditor) {
    fun custom(): List<CustomProvider> {
        val names = registry().optJSONObject(NAMES) ?: return emptyList()
        return names.keys().asSequence()
            .sortedBy { it.removePrefix(CUSTOM_PREFIX).toIntOrNull() ?: 0 }
            .map { CustomProvider(it, names.getString(it)) }
            .toList()
    }

    fun addCustom(name: String): String {
        val registry = registry()
        val serial = registry.optInt(SERIAL, 0) + 1
        val id = CUSTOM_PREFIX + serial
        val names = registry.optJSONObject(NAMES) ?: JSONObject()
        save(registry.put(SERIAL, serial).put(NAMES, names.put(id, name.trim())))
        return id
    }

    fun renameCustom(id: String, name: String) {
        val registry = registry()
        val names = registry.optJSONObject(NAMES) ?: return
        if (names.has(id)) save(registry.put(NAMES, names.put(id, name.trim())))
    }

    fun removeCustom(id: String) {
        val registry = registry()
        val names = registry.optJSONObject(NAMES) ?: return
        if (!names.has(id)) return
        if (selected() == id) settings.setString(SettingKeys.AiAssistantProvider.STORAGE, null)
        if (generationId() == id) settings.setString(SettingKeys.AiAssistantGenerateProvider.STORAGE, null)
        names.remove(id)
        save(registry.put(NAMES, names))
        credentials.clear(AiEndpoints.tokenId(id))
        settings.setString(AiEndpoints.endpointKey(id), null)
        settings.setString(modelKey(id), null)
    }

    fun selected(): String = AiEndpoints.selected(settings)

    fun generationId(): String = AiEndpoints.generating(settings)

    fun select(id: String) {
        if (known(id) == null) return
        settings.setString(SettingKeys.AiAssistantProvider.STORAGE, id)
        if (id != JEV) settings.setString(SettingKeys.AiAssistantGenerateProvider.STORAGE, id)
    }

    fun endpoint(id: String): String = AiEndpoints.endpoint(settings, id)

    fun model(id: String): String = stored(modelKey(id)) ?: builtIn(id)?.model.orEmpty()

    fun setEndpoint(id: String, text: String): Boolean {
        val address = text.trim()
        if (address.isNotEmpty() && Endpoint.userSupplied(address) == null) return false
        settings.setString(AiEndpoints.endpointKey(id), address.takeIf { it != builtIn(id)?.endpoint }.orEmpty())
        return true
    }

    fun setModel(id: String, text: String) {
        val model = text.trim()
        settings.setString(modelKey(id), model.takeIf { it != builtIn(id)?.model }.orEmpty())
    }

    fun setToken(id: String, value: String): Boolean = credentials.save(AiEndpoints.tokenId(id), value, endpoint(id))

    fun tokenStatus(id: String): CredentialStatus = credentials.status(AiEndpoints.tokenId(id))

    fun current(): ProviderTarget? = ready(selected())

    fun generation(): ProviderTarget? = ready(generationId())

    fun draft(id: String): ProviderTarget? {
        val endpoint = Endpoint.userSupplied(endpoint(id)) ?: return null
        val rule = builtIn(id)?.token ?: TokenRule.OPTIONAL
        val filled = rule != TokenRule.NONE && tokenStatus(id) is CredentialStatus.Filled
        return ProviderTarget(id, endpoint, model(id), AiEndpoints.tokenId(id).takeIf { filled })
    }

    fun translationTarget(): AiTarget? {
        val target = generation() ?: return null
        val body = ChatProtocol.translationFields(target, AiOptions.from(settings))
        return AiTarget(target.id, target.endpoint.address, target.headers, body, target.secrets)
    }

    private fun ready(id: String): ProviderTarget? {
        val target = draft(id) ?: return null
        if (target.model.isEmpty()) return null
        val rule = builtIn(id)?.token ?: TokenRule.OPTIONAL
        val needsToken = rule == TokenRule.REQUIRED ||
            (
                rule == TokenRule.REQUIRED_WHEN_OFFICIAL &&
                    target.endpoint.host == Endpoint.builtIn(builtIn(id)!!.endpoint)!!.host
                )
        return target.takeUnless { needsToken && !it.authorized }
    }

    private fun builtIn(id: String) = BUILT_IN_PROVIDERS.find { it.id == id }

    private fun known(id: String?): String? = AiEndpoints.known(settings, id)

    private fun stored(key: String): String? = settings.getString(key, null)?.ifEmpty { null }

    private fun registry(): JSONObject = AiEndpoints.registry(settings)

    private fun save(registry: JSONObject) = settings.setString(REGISTRY, registry.toString())

    private fun modelKey(id: String) = "ai_assistant.model_$id"

    private companion object {
        const val REGISTRY = AiEndpoints.REGISTRY
        const val SERIAL = "serial"
        const val NAMES = AiEndpoints.REGISTERED_NAMES
        const val CUSTOM_PREFIX = "user_"
    }
}
