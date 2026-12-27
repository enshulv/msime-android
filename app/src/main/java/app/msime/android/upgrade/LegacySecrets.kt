package app.msime.android.upgrade

import app.msime.android.settings.AsrProvider
import app.msime.android.settings.PolishProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.tokenKey
import org.json.JSONObject

fun interface SecretSaver {
    fun save(id: String, oldAddress: String, secret: String): Boolean
}

internal class Secret(val id: String, val oldAddress: String, val value: String)

internal class Secrets(val storable: List<Secret>, val unstorable: List<String>, val refused: Set<String>)

internal data class Webdav(val url: String, val username: String, val password: String)

internal val WEBDAV_GROUPS = listOf("dictionary_sync_webdav", "settings_sync_webdav", "cloud_clipboard_webdav")

internal fun oldWebdav(preferences: JSONObject): List<Webdav> = WEBDAV_GROUPS.map { name ->
    val group = preferences.group(name)
    Webdav(group.text("url", ""), group.text("username", ""), group.text("password", ""))
}.filter { it.url.isNotBlank() }.distinct()

private val SECRET_FIELDS = listOf("token", "key", "secret")

internal class TranslationKey(val section: String, val field: String, val id: String)

internal val TRANSLATION_KEYS = listOf(
    TranslationKey("tencent_tmt", "secret_id", SecretKeys.TencentTmtSecretId.KEY),
    TranslationKey("tencent_tmt", "secret_key", SecretKeys.TencentTmtSecretKey.KEY),
    TranslationKey("aliyun_translation", "access_key_id", SecretKeys.AliyunMtSecretId.KEY),
    TranslationKey("aliyun_translation", "access_key_secret", SecretKeys.AliyunMtSecretKey.KEY),
    TranslationKey("niutrans", "app_id", SecretKeys.NiutransAppId.KEY),
    TranslationKey("niutrans", "apikey", SecretKeys.NiutransApikey.KEY)
)

internal fun legacySecrets(preferences: JSONObject, disk: Webdav? = null): Secrets {
    val voice = preferences.group("voice_input")
    val storable = LinkedHashMap<String, Secret>()
    val unstorable = ArrayList<String>()
    val refused = HashSet<String>()

    fun add(id: String, value: String, oldAddress: String = "") {
        if (value.isNotBlank()) storable.getOrPut(id) { Secret(id, oldAddress, value) }
    }

    val asrName = voice.text("asr_provider", "local")
    val recognizer = AsrProvider.values().firstOrNull { it.id == asrName }
    val current = recognizer?.tokenKey()
    if (current != null) {
        val token = voice.text("asr_token", "").ifBlank { voice.group("asr_tokens").text(asrName, "") }
        add(current, token, voice.text("asr_endpoint", "").takeUnless { foreignEndpoint(recognizer, it) }.orEmpty())
    }
    val asrTokens = voice.group("asr_tokens")
    for (name in asrTokens.keys()) {
        val provider = AsrProvider.values().firstOrNull { it.id == name } ?: continue
        val id = provider.tokenKey() ?: continue
        if (provider != AsrProvider.CUSTOM) {
            add(id, asrTokens.text(name, ""))
        } else if (provider != recognizer && asrTokens.text(name, "").isNotBlank()) {
            unstorable += id
            refused += asrTokens.text(name, "")
        }
    }
    add(SecretKeys.VoiceInputAsrAppKey.KEY, voice.text("asr_app_key", ""))

    val polishName = voice.text("polish_provider", "")
    val polishEndpoint = voice.text("polish_endpoint", "")
    val polisher = polishProvider(polishName, polishEndpoint)
    if (polisher != null) {
        val token = voice.text("polish_token", "").ifBlank { voice.group("polish_tokens").text(polishName, "") }
        add(polisher.tokenKey(), token, polishEndpoint)
    }
    val polishTokens = voice.group("polish_tokens")
    for (name in polishTokens.keys()) {
        val provider = polishProvider(name, "") ?: continue
        if (provider != PolishProvider.CUSTOM) {
            add(provider.tokenKey(), polishTokens.text(name, ""))
        } else if (provider != polisher && polishTokens.text(name, "").isNotBlank()) {
            unstorable += provider.tokenKey()
            refused += polishTokens.text(name, "")
        }
    }

    for (key in TRANSLATION_KEYS) add(key.id, preferences.group(key.section).text(key.field, ""))
    val assistant = planAi(preferences)
    for (secret in assistant.secrets) add(secret.id, secret.value, secret.oldAddress)
    assistant.unplacedKey?.let(refused::add)
    if (disk != null) add(SecretKeys.SyncWebdavPassword.KEY, disk.password, disk.url)
    return Secrets(storable.values.toList(), unstorable, refused)
}

internal fun unkeptServices(preferences: JSONObject, kept: Set<String>): List<String> {
    val voice = preferences.group("voice_input")
    val assistant = preferences.group("ai_assistant")
    val held = LinkedHashMap<Pair<String, String>, String>()
    val groups = listOf("asr" to voice.group("asr_tokens"), "polish" to voice.group("polish_tokens"))
    for ((kind, group) in groups + ("ai" to assistant.group("tokens"))) {
        for (name in group.keys()) held[kind to name] = group.text(name, "")
    }
    val recognizer = "asr" to voice.text("asr_provider", "local")
    held[recognizer] = voice.text("asr_token", "").ifBlank { held[recognizer].orEmpty() }
    voice.text("polish_token", "").takeIf { it.isNotBlank() }
        ?.let { held["polish" to voice.text("polish_provider", "polish")] = it }
    assistant.text("token", "").takeIf { it.isNotBlank() }
        ?.let { held["ai" to assistant.text("provider", "ai_assistant")] = it }
    val cloud = preferences.group("cloud_candidate_provider")
    cloud.keys().asSequence().filter { field -> SECRET_FIELDS.any { field.contains(it) } }
        .map { cloud.text(it, "") }.firstOrNull { it.isNotBlank() }
        ?.let { held["cloud" to "cloud_candidate_provider"] = it }
    return held.filterValues { it.isNotBlank() && it !in kept }.keys.map { it.second }.distinct()
}

internal fun foreignEndpoint(provider: AsrProvider, endpoint: String): Boolean =
    endpoint != provider.endpoint && AsrProvider.values().any { it != provider && it.endpoint == endpoint }
