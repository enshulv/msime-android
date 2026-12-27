package app.msime.android.settings

import java.net.URI
import java.net.URISyntaxException

private const val OPENAI_AUDIO = "https://api.openai.com/v1/audio/transcriptions"

enum class AsrProvider(val id: String, val endpoint: String, val model: String) {
    DOUBAO("doubao", "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async", ""),
    OPENAI("openai", OPENAI_AUDIO, "whisper-1"),
    SILICONFLOW("siliconflow", "https://api.siliconflow.cn/v1/audio/transcriptions", "FunAudioLLM/SenseVoiceSmall"),
    GROQ("groq", "https://api.groq.com/openai/v1/audio/transcriptions", "whisper-large-v3-turbo"),
    ZHIPU("zhipu", "https://open.bigmodel.cn/api/paas/v4/audio/transcriptions", "glm-asr"),
    MINIMAX("minimax", "https://api.minimax.cn/v1/speech_to_text", "asr-1.0"),
    CUSTOM("custom", "", ""),
    LOCAL("local", "", "");

    val cloud: Boolean get() = this != LOCAL

    val streaming: Boolean get() = this == DOUBAO || this == LOCAL

    val takesLanguage: Boolean get() = this != LOCAL && this != DOUBAO && this != SILICONFLOW
}

const val LANGUAGE_AWARE_LOCAL_MODEL = "sense-voice-small"

const val DEEPSEEK_DOMAIN = "deepseek.com"

fun hostWithin(host: String, domain: String): Boolean = host == domain || host.endsWith(".$domain")

fun addressWithin(address: String, domain: String): Boolean {
    val host = try {
        URI(address).host
    } catch (e: URISyntaxException) {
        null
    }
    return host != null && hostWithin(host.lowercase(), domain)
}

enum class PolishProvider(val id: String, val endpoint: String, val model: String) {
    DEEPSEEK("deepseek", "https://api.deepseek.com/chat/completions", "deepseek-v4-flash"),
    SILICONFLOW("siliconflow", "https://api.siliconflow.cn/v1/chat/completions", "Qwen/Qwen3-8B"),
    OPENAI("openai", "https://api.openai.com/v1/chat/completions", "gpt-4o-mini"),
    GROQ("groq", "https://api.groq.com/openai/v1/chat/completions", "qwen/qwen3.8-27b"),
    MINIMAX("minimax", "https://api.minimax.cn/v1/chat/completions", "MiniMax-M3.1-Flash-Preview"),
    MOONSHOT("moonshot", "https://api.moonshot.cn/v1/chat/completions", "kimi-k2-0905-preview"),
    ZHIPU("zhipu", "https://open.bigmodel.cn/api/paas/v4/chat/completions", "glm-4-flash"),
    DASHSCOPE("dashscope", "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions", "qwen-plus"),
    VOLCENGINE("volcengine", "https://ark.cn-beijing.volces.com/api/v3/chat/completions", "doubao-seed-1.6-flash"),
    OPENROUTER("openrouter", "https://openrouter.ai/api/v1/chat/completions", "openrouter/auto"),
    CUSTOM("custom", "", "")
}

fun AsrProvider.tokenKey(): String? = when (this) {
    AsrProvider.DOUBAO -> SecretKeys.VoiceInputAsrTokenDoubao.KEY
    AsrProvider.OPENAI -> SecretKeys.VoiceInputAsrTokenOpenai.KEY
    AsrProvider.SILICONFLOW -> SecretKeys.VoiceInputAsrTokenSiliconflow.KEY
    AsrProvider.GROQ -> SecretKeys.VoiceInputAsrTokenGroq.KEY
    AsrProvider.ZHIPU -> SecretKeys.VoiceInputAsrTokenZhipu.KEY
    AsrProvider.MINIMAX -> SecretKeys.VoiceInputAsrTokenMinimax.KEY
    AsrProvider.CUSTOM -> SecretKeys.VoiceInputAsrTokenCustom.KEY
    AsrProvider.LOCAL -> null
}

fun PolishProvider.tokenKey(): String = when (this) {
    PolishProvider.DEEPSEEK -> SecretKeys.VoiceInputPolishTokenDeepseek.KEY
    PolishProvider.SILICONFLOW -> SecretKeys.VoiceInputPolishTokenSiliconflow.KEY
    PolishProvider.OPENAI -> SecretKeys.VoiceInputPolishTokenOpenai.KEY
    PolishProvider.GROQ -> SecretKeys.VoiceInputPolishTokenGroq.KEY
    PolishProvider.MINIMAX -> SecretKeys.VoiceInputPolishTokenMinimax.KEY
    PolishProvider.MOONSHOT -> SecretKeys.VoiceInputPolishTokenMoonshot.KEY
    PolishProvider.ZHIPU -> SecretKeys.VoiceInputPolishTokenZhipu.KEY
    PolishProvider.DASHSCOPE -> SecretKeys.VoiceInputPolishTokenDashscope.KEY
    PolishProvider.VOLCENGINE -> SecretKeys.VoiceInputPolishTokenVolcengine.KEY
    PolishProvider.OPENROUTER -> SecretKeys.VoiceInputPolishTokenOpenrouter.KEY
    PolishProvider.CUSTOM -> SecretKeys.VoiceInputPolishTokenCustom.KEY
}
