package app.msime.android.services.translation

import app.msime.android.net.Endpoint
import app.msime.android.settings.SettingKeys
import org.json.JSONArray
import org.json.JSONObject

private val LANGUAGE_NAMES = mapOf(
    "zh" to "中文", "en" to "英语", "fr" to "法语", "ja" to "日语", "es" to "西班牙语", "ru" to "俄语",
    "de" to "德语", "ko" to "韩语", "th" to "泰语", "vi" to "越南语", "it" to "意大利语"
)

private const val SHORT_TEXT = 40
private const val SHORT_ANSWER = 128
private const val LONGEST_ANSWER = 2048
private const val TOKENS_PER_CHARACTER = 4

private fun tokensFor(text: String): Int =
    if (text.length <= SHORT_TEXT) SHORT_ANSWER else minOf(text.length * TOKENS_PER_CHARACTER, LONGEST_ANSWER)

internal fun languageName(code: String): String = LANGUAGE_NAMES[code] ?: code

internal fun bilibili(endpoint: Endpoint, model: String): TranslationService {
    val values = SettingKeys.BilibiliTranslateModel.VALUES
    val chosen = if (model in values) model else SettingKeys.BilibiliTranslateModel.DEFAULT
    return TranslationService(
        id = "bilibili",
        identity = identityOf("bilibili", chosen),
        batchSize = 1,
        requestMillis = 5_000,
        budgetMillis = 6_000,
        stopOnFailure = false,
        request = { words, from, to, timeouts ->
            val instruction = "请把下面的${languageName(from)}翻译成${languageName(to)}，只输出译文。\n\n${words.single()}"
            val body = JSONObject()
                .put("model", chosen)
                .put("messages", JSONArray().put(chatMessage("user", instruction)))
                .put("temperature", 0)
                .put("max_tokens", tokensFor(words.single()))
                .put("stream", false)
                .put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            post("bilibili", endpoint, timeouts, body.toString(), JSON_CONTENT_TYPE)
        },
        parse = { body, _ -> parsed { listOf(chatContent(body).trim()) } }
    )
}
