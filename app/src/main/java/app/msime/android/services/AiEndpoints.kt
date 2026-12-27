package app.msime.android.services

import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.boundedJson
import org.json.JSONObject

object AiEndpoints {
    val defaults: Map<String, String> = mapOf(
        "deepseek" to "https://api.deepseek.com/chat/completions",
        "openai" to "https://api.openai.com/v1/chat/completions",
        "siliconflow" to "https://api.siliconflow.cn/v1/chat/completions",
        "groq" to "https://api.groq.com/openai/v1/chat/completions",
        "minimax" to "https://api.minimax.cn/v1/chat/completions",
        "moonshot" to "https://api.moonshot.cn/v1/chat/completions",
        "zhipu" to "https://open.bigmodel.cn/api/paas/v4/chat/completions",
        "dashscope" to "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions",
        "volcengine" to "https://ark.cn-beijing.volces.com/api/v3/chat/completions",
        "openrouter" to "https://openrouter.ai/api/v1/chat/completions",
        "ollama" to "http://localhost:11434/v1/chat/completions",
        "custom" to "",
        "jev" to "https://api.typesafe.ai/v1/systemone"
    )

    const val JEV = "jev"
    const val REGISTRY = "ai_assistant.custom_providers"
    const val REGISTERED_NAMES = "names"

    fun known(settings: SettingsStore, id: String?): String? =
        id?.takeIf { it in defaults || registry(settings).optJSONObject(REGISTERED_NAMES)?.has(it) == true }

    fun registry(settings: SettingsStore): JSONObject = settings.getString(REGISTRY, null)?.ifEmpty { null }
        ?.let { runCatching { JSONObject(boundedJson(it)) }.getOrNull() } ?: JSONObject()

    fun selected(settings: SettingsStore): String =
        known(settings, settings.getString(SettingKeys.AiAssistantProvider.STORAGE, null))
            ?: SettingKeys.AiAssistantProvider.DEFAULT

    fun generating(settings: SettingsStore): String =
        known(settings, settings.getString(SettingKeys.AiAssistantGenerateProvider.STORAGE, null))
            ?.takeIf { it != JEV }
            ?: SettingKeys.AiAssistantGenerateProvider.DEFAULT

    fun tokenId(id: String) = "ai_assistant.token_$id"

    fun endpointKey(id: String) = "ai_assistant.endpoint_$id"

    fun endpoint(settings: SettingsStore, id: String): String =
        settings.getString(endpointKey(id), null)?.ifEmpty { null } ?: defaults[id].orEmpty()
}
