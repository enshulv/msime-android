package app.msime.android.services

import app.msime.android.settings.AsrProvider
import app.msime.android.settings.PolishProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceSecretAddressesTest {
    private val settings = SettingsStore(FakeContext())
    private val voice = VoiceSettings(settings)

    private fun address(id: String) = secretAddress(id, settings)

    @Test
    fun theKeyOfTheSelectedServiceFollowsTheAddressTheUserTyped() {
        voice.setAsrProvider(AsrProvider.OPENAI)
        voice.setAsrEndpoint("https://proxy.example/v1/audio/transcriptions")

        assertEquals(
            "https://proxy.example/v1/audio/transcriptions",
            address(SecretKeys.VoiceInputAsrTokenOpenai.KEY)
        )
        assertEquals(AsrProvider.GROQ.endpoint, address(SecretKeys.VoiceInputAsrTokenGroq.KEY))
    }

    @Test
    fun bothDoubaoCredentialsGoToTheSameAddress() {
        assertEquals(AsrProvider.DOUBAO.endpoint, address(SecretKeys.VoiceInputAsrTokenDoubao.KEY))
        assertEquals(AsrProvider.DOUBAO.endpoint, address(SecretKeys.VoiceInputAsrAppKey.KEY))
    }

    @Test
    fun polishKeysFollowThePolishAddress() {
        settings.setString(SettingKeys.VoiceInputPolishEndpoint.STORAGE, "https://llm.example/v1/chat/completions")

        assertEquals(
            "https://llm.example/v1/chat/completions",
            address(SecretKeys.VoiceInputPolishTokenDeepseek.KEY)
        )
        assertEquals(PolishProvider.OPENAI.endpoint, address(SecretKeys.VoiceInputPolishTokenOpenai.KEY))
    }
}
