package app.msime.android.upgrade

import app.msime.android.settings.SettingKeys
import java.net.URI
import org.json.JSONObject

private const val SECTION = "ai_assistant"
private const val LEGACY_TOKEN_PROVIDER = "deepseek"
internal const val AI_TOKEN_PREFIX = "ai_assistant.token_"

private class OldProvider(val old: String, val id: String, val address: String)

private val CARRIED_PROVIDERS = listOf(
    OldProvider("deepseek", "deepseek", "https://api.deepseek.com/chat/completions"),
    OldProvider("openai", "openai", "https://api.openai.com/v1/chat/completions"),
    OldProvider("siliconflow", "siliconflow", "https://api.siliconflow.cn/v1/chat/completions"),
    OldProvider("groq", "groq", "https://api.groq.com/openai/v1/chat/completions"),
    OldProvider("minimax", "minimax", "https://api.minimax.cn/v1/chat/completions"),
    OldProvider("kimi", "moonshot", "https://api.moonshot.cn/v1/chat/completions"),
    OldProvider("zhipu", "zhipu", "https://open.bigmodel.cn/api/paas/v4/chat/completions"),
    OldProvider("qwen", "dashscope", "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"),
    OldProvider("volcengine", "volcengine", "https://ark.cn-beijing.volces.com/api/v3/chat/completions"),
    OldProvider("openrouter", "openrouter", "https://openrouter.ai/api/v1/chat/completions"),
    OldProvider("ollama", "ollama", "http://localhost:11434/v1/chat/completions"),
    OldProvider("custom", "custom", "")
)

internal class AiPlan(
    val values: Map<String, Any>,
    val secrets: List<Secret>,
    val providerMissing: Boolean,
    val unplacedKey: String?
)

internal fun planAi(preferences: JSONObject): AiPlan {
    val assistant = preferences.group(SECTION)
    val chosen = assistant.text("provider", LEGACY_TOKEN_PROVIDER)
    val selected = CARRIED_PROVIDERS.firstOrNull { it.old == chosen }
    val values = LinkedHashMap<String, Any>()
    val secrets = ArrayList<Secret>()
    for (provider in CARRIED_PROVIDERS) {
        val current = provider == selected
        val address = addressOf(assistant, provider, current)
        if (address.isNotBlank() && address != provider.address) {
            values["ai_assistant.endpoint_${provider.id}"] = address
        }
        val model = modelOf(assistant, provider, current, address)
        if (model.isNotBlank()) values["ai_assistant.model_${provider.id}"] = model
        val token = tokenOf(assistant, provider, address.ifBlank { provider.address })
        if (token.isNotBlank()) {
            secrets += Secret(AI_TOKEN_PREFIX + provider.id, address.ifBlank { provider.address }, token)
        }
    }
    values += wordingOf(assistant)
    if (selected != null) values += choiceOf(assistant, selected)
    val used = assistant.opt("enabled") == true || holdsAKey(assistant)
    val single = assistant.text("token", "")
    val unplaced = single.takeIf { it.isNotBlank() && secrets.none { secret -> secret.value == it } }
        ?.takeIf { !deepSeekIsOfficial(assistant, selected) }
    return AiPlan(values, secrets, selected == null && used, unplaced)
}

private fun deepSeekIsOfficial(assistant: JSONObject, selected: OldProvider?): Boolean {
    val deepSeek = CARRIED_PROVIDERS.first { it.old == LEGACY_TOKEN_PROVIDER }
    return originOf(addressOf(assistant, deepSeek, deepSeek == selected)) == originOf(deepSeek.address)
}

private fun addressOf(assistant: JSONObject, provider: OldProvider, current: Boolean): String {
    val chosen = if (current) assistant.text("endpoint", "") else ""
    return chosen.ifBlank { assistant.group("endpoints").text(provider.old, "") }
        .ifBlank { provider.address }
        .trim()
}

private fun modelOf(assistant: JSONObject, provider: OldProvider, current: Boolean, address: String): String {
    val chosen = if (current) assistant.text("model", "") else ""
    val model = chosen.ifBlank { assistant.group("models").text(provider.old, "") }.trim()
    return if (provider.old == "volcengine") replacementFor(model, address) else model
}

private fun tokenOf(assistant: JSONObject, provider: OldProvider, address: String): String {
    val tokens = assistant.group("tokens")
    val origin = originOf(address)
    if (origin != null && tokens.has(origin)) return tokens.text(origin, "")
    if (origin != null && origin == originOf(provider.address) && tokens.has(provider.old)) {
        return tokens.text(provider.old, "")
    }
    val official = provider.old == LEGACY_TOKEN_PROVIDER && origin == originOf(provider.address)
    return if (official) assistant.text("token", "") else ""
}

private fun originOf(address: String): String? {
    val uri = runCatching { URI(address.trim()) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    val host = uri.host?.lowercase() ?: return null
    val port = if (uri.port >= 0) {
        uri.port
    } else if (scheme == "http") {
        80
    } else {
        443
    }
    return "$scheme://$host:$port"
}

private fun holdsAKey(assistant: JSONObject): Boolean {
    val tokens = assistant.group("tokens")
    return assistant.text("token", "").isNotBlank() ||
        tokens.keys().asSequence().any { tokens.text(it, "").isNotBlank() }
}

private fun choiceOf(assistant: JSONObject, selected: OldProvider): Map<String, Any> {
    val values = LinkedHashMap<String, Any>()
    if (selected.id != SettingKeys.AiAssistantProvider.DEFAULT) {
        values[SettingKeys.AiAssistantProvider.STORAGE] = selected.id
        values[SettingKeys.AiAssistantGenerateProvider.STORAGE] = selected.id
    }
    if (assistant.opt("enabled") == true) values[SettingKeys.AiAssistantEnabled.STORAGE] = true
    return values
}

private fun wordingOf(assistant: JSONObject): Map<String, Any> {
    val values = LinkedHashMap<String, Any>()
    val thinking = assistant.text("thinking", "")
    if (thinking in SettingKeys.AiAssistantThinking.VALUES && thinking != SettingKeys.AiAssistantThinking.DEFAULT) {
        values[SettingKeys.AiAssistantThinking.STORAGE] = thinking
    }
    val limit = (assistant.opt("candidate_limit") as? Number)?.toInt()
    if (limit != null && limit != SettingKeys.AiAssistantCandidateLimit.DEFAULT) {
        values[SettingKeys.AiAssistantCandidateLimit.STORAGE] =
            limit.coerceIn(SettingKeys.AiAssistantCandidateLimit.MIN, SettingKeys.AiAssistantCandidateLimit.MAX)
    }
    val slot = assistant.text("prompt_id", "")
    if (slot in SettingKeys.AiAssistantPromptId.VALUES && slot != SettingKeys.AiAssistantPromptId.DEFAULT) {
        values[SettingKeys.AiAssistantPromptId.STORAGE] = slot
    }
    val prompts = listOf(
        "prompt_custom_1" to SettingKeys.AiAssistantPromptCustom1.STORAGE,
        "prompt_custom_2" to SettingKeys.AiAssistantPromptCustom2.STORAGE,
        "prompt_custom_3" to SettingKeys.AiAssistantPromptCustom3.STORAGE
    )
    for ((field, key) in prompts) {
        val prompt = assistant.text(field, "")
        if (prompt.isNotBlank()) values[key] = prompt
    }
    return values
}
