package app.msime.android.services.ai

import app.msime.android.credentials.AesGcmCipher
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.Revealed
import app.msime.android.net.Endpoint
import app.msime.android.net.SecretUse
import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import java.io.File
import java.nio.file.Files
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class MemoryCipher : AesGcmCipher() {
    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    override fun sealingKey() = key
    override fun openingKey() = key
}

class AiFixture {
    val settings = SettingsStore(FakeContext())
    val directory: File = Files.createTempDirectory("ai").toFile().apply { deleteOnExit() }
    val credentials = CredentialStore(directory, MemoryCipher())
    val providers = AiProviders(settings, credentials)

    fun authorization(target: ProviderTarget): String? = authorization(target.secrets, target.endpoint)

    fun authorization(secrets: SecretUse?, endpoint: Endpoint): String? {
        if (secrets == null) return null
        val values = secrets.ids.map {
            (credentials.revealForTransport(it, endpoint.origin) as? Revealed.Value)?.value
        }
        return secrets.attach(values)?.headers?.single { it.first == "Authorization" }?.second
    }

    fun ready(id: String = "deepseek", token: String = "sk-token-1") {
        providers.select(id)
        providers.setToken(id, token)
    }
}
