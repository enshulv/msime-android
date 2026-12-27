package app.msime.android.services.sync

import app.msime.android.credentials.CredentialEditor
import app.msime.android.credentials.CredentialStatus
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.StringSetting
import app.msime.android.settings.choose
import app.msime.android.settings.read

private const val ANDROID_ROOT = "msime-android"
private const val WINDOWS_ROOT = "msime"

internal sealed interface Configured {
    object Off : Configured

    class Missing(val keys: List<String>) : Configured

    class Ready(val open: (android: Boolean, send: Sender) -> RemoteStore?) : Configured
}

internal fun s3Root(prefix: String, android: Boolean): List<String> {
    val segments = prefix.split('/').filter { it.isNotEmpty() }
    return if (android) remoteRoot(segments, ANDROID_ROOT) else segments
}

internal fun configure(settings: SettingsStore, credentials: CredentialEditor, clock: () -> Long): Configured {
    fun text(setting: StringSetting) = settings.read(setting).orEmpty().trim()
    fun stored(key: String) = credentials.status(key) is CredentialStatus.Filled
    return when (settings.choose(SettingKeys.SyncBackend)) {
        "webdav" -> {
            val url = text(SettingKeys.SyncWebdavUrl)
            if (url.isEmpty()) return Configured.Missing(listOf(SettingKeys.SyncWebdavUrl.KEY))
            val user = text(SettingKeys.SyncWebdavUsername)
            Configured.Ready { android, send ->
                WebDavStore.create(url, user, if (android) ANDROID_ROOT else WINDOWS_ROOT, send)
            }
        }

        "s3" -> {
            val endpoint = text(SettingKeys.SyncS3Endpoint)
            val bucket = text(SettingKeys.SyncS3Bucket)
            val missing = listOfNotNull(
                SettingKeys.SyncS3Endpoint.KEY.takeIf { endpoint.isEmpty() },
                SettingKeys.SyncS3Bucket.KEY.takeIf { bucket.isEmpty() }
            ) + listOf(SecretKeys.SyncS3AccessKey.KEY, SecretKeys.SyncS3SecretKey.KEY).filterNot(::stored)
            if (missing.isNotEmpty()) return Configured.Missing(missing)
            val config = S3Config(
                endpoint = endpoint,
                bucket = bucket,
                region = text(SettingKeys.SyncS3Region)
                    .ifEmpty { SettingKeys.SyncS3Region.DEFAULT },
                pathStyle = settings.read(SettingKeys.SyncS3PathStyle)
            )
            val prefix = settings.read(SettingKeys.SyncS3Prefix)
                .orEmpty()
            Configured.Ready { android, send -> S3Store.create(config, s3Root(prefix, android), send, clock) }
        }

        else -> Configured.Off
    }
}
