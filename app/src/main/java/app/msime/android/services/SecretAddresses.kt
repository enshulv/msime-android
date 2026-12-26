package app.msime.android.services

import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.net.belongsTo
import app.msime.android.net.boundHost
import app.msime.android.net.confirm
import app.msime.android.net.hostOf
import app.msime.android.net.save
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.PolishProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import app.msime.android.settings.read
import app.msime.android.settings.tokenKey

internal val SECRET_ADDRESSES: Map<String, (SettingsStore) -> String> = mapOf<String, (SettingsStore) -> String>(
    SecretKeys.TencentTmtSecretId.KEY to { _ -> TENCENT_ADDRESS },
    SecretKeys.TencentTmtSecretKey.KEY to { _ -> TENCENT_ADDRESS },
    SecretKeys.AliyunMtSecretId.KEY to { _ -> ALIYUN_ADDRESS },
    SecretKeys.AliyunMtSecretKey.KEY to { _ -> ALIYUN_ADDRESS },
    SecretKeys.NiutransAppId.KEY to { _ -> NIUTRANS_ADDRESS },
    SecretKeys.NiutransApikey.KEY to { _ -> NIUTRANS_ADDRESS },
    SecretKeys.CustomTranslationApiKey.KEY to { settings ->
        settings.getString(SettingKeys.CustomTranslationEndpoint.STORAGE, null).orEmpty()
    },
    SecretKeys.SyncWebdavPassword.KEY to { settings ->
        settings.read(SettingKeys.SyncWebdavUrl).orEmpty()
    },
    SecretKeys.SyncS3AccessKey.KEY to ::syncS3Address,
    SecretKeys.SyncS3SecretKey.KEY to ::syncS3Address
) + voiceAddresses() + AiEndpoints.defaults.keys.associate { id ->
    AiEndpoints.tokenId(id) to { settings: SettingsStore -> AiEndpoints.endpoint(settings, id) }
}

private fun voiceAddresses(): Map<String, (SettingsStore) -> String> {
    val recognition = AsrProvider.values().mapNotNull { provider ->
        provider.tokenKey()?.let { it to { store: SettingsStore -> VoiceSettings(store).asrAddress(provider) } }
    }
    val polish = PolishProvider.values().map { provider ->
        provider.tokenKey() to { store: SettingsStore -> VoiceSettings(store).polishAddress(provider) }
    }
    val appKey = SecretKeys.VoiceInputAsrAppKey.KEY to
        { store: SettingsStore -> VoiceSettings(store).asrAddress(AsrProvider.DOUBAO) }
    return (recognition + polish + appKey).toMap()
}

private fun syncS3Address(settings: SettingsStore): String {
    val endpoint = settings.read(SettingKeys.SyncS3Endpoint).orEmpty()
    if (endpoint.isBlank()) return ""
    return s3Address(
        endpoint,
        settings.read(SettingKeys.SyncS3Bucket).orEmpty(),
        settings.read(SettingKeys.SyncS3PathStyle)
    )
}

internal const val CLOUD_ADDRESS = "https://inputtools.google.com/request"
internal const val BILIBILI_ADDRESS = "https://index-translate.bilibili.com/v1/chat/completions"
internal const val TENCENT_ADDRESS = "https://tmt.tencentcloudapi.com/"
internal const val ALIYUN_ADDRESS = "https://mt.aliyuncs.com/"
internal const val NIUTRANS_ADDRESS = "https://api.niutrans.com/v2/text/translate"

fun secretAddress(id: String, settings: SettingsStore): String? = SECRET_ADDRESSES[id]?.invoke(settings)

fun s3Address(endpoint: String, bucket: String, pathStyle: Boolean): String {
    val address = endpoint.trim()
    val complete = if ("://" in address) address else "https://$address"
    return if (pathStyle) complete else complete.replaceFirst("://", "://${bucket.trim()}.")
}

enum class SecretSave { SAVED, ADDRESS_CHANGED, NOT_SAVED }

fun CredentialEditor.saveSecret(id: String, value: String, shownHost: String?, settings: SettingsStore): SecretSave {
    val address = secretAddress(id, settings).orEmpty()
    if (value.isNotBlank() && hostOf(address) != shownHost) return SecretSave.ADDRESS_CHANGED
    return if (save(id, value, address)) SecretSave.SAVED else SecretSave.NOT_SAVED
}

fun CredentialEditor.boundHost(id: String): String? = (status(id) as? CredentialStatus.Filled)?.boundHost()

fun targetHost(id: String, settings: SettingsStore): String? = secretAddress(id, settings)?.let(::hostOf)

fun CredentialEditor.heldForAnotherAddress(id: String, settings: SettingsStore): Boolean {
    val status = status(id) as? CredentialStatus.Filled ?: return false
    val address = secretAddress(id, settings) ?: return false
    return hostOf(address) != null && !status.belongsTo(address)
}

fun CredentialEditor.confirmSecret(id: String, shownHost: String?, settings: SettingsStore): SecretSave {
    val address = secretAddress(id, settings).orEmpty()
    if (hostOf(address) != shownHost) return SecretSave.ADDRESS_CHANGED
    return if (confirm(id, address)) SecretSave.SAVED else SecretSave.NOT_SAVED
}
