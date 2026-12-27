package app.msime.android.ime

import android.content.Context
import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.Revealed
import app.msime.android.credentials.SecretCipher
import app.msime.android.net.hostOf
import app.msime.android.settings.SettingsRewrite
import app.msime.android.settings.SettingsStore
import app.msime.android.upgrade.LegacyFixture
import app.msime.android.upgrade.SendingRules
import java.io.File
import java.io.IOException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val OPENAI = "voice_input.asr_token_openai"
private const val CUSTOM = "voice_input.asr_token_custom"

@RunWith(RobolectricTestRunner::class)
class ReleasedSecretsTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val directory = File(context.cacheDir, "released-secrets")
    private val cipher = object : SecretCipher {
        override fun seal(plain: ByteArray, context: ByteArray) = plain

        override fun open(sealed: ByteArray, context: ByteArray) = sealed
    }
    private val editor = CredentialStore(directory, cipher).editor()
    private val settings = SettingsStore(context)

    @After
    fun tearDown() {
        directory.deleteRecursively()
        settings.raw().edit().clear().commit()
    }

    private fun custom(endpoint: String) {
        settings.setString("voice_input.asr_provider", "custom")
        settings.setString("voice_input.asr_endpoint", endpoint)
    }

    private fun upgradedKey(voice: String, id: String): String? {
        val old = LegacyFixture(
            preferences = settings.raw(),
            sending = releasedSendingRules(context),
            store = { key, oldAddress, secret -> saveReleasedSecret(editor, settings, key, oldAddress, secret) }
        )
        try {
            old.preferences("""{"voice_input":$voice}""")
            old.run()
        } finally {
            old.delete()
        }
        assertFalse(settings.raw().getBoolean("voice_input.voice_input", false))
        return (editor.status(id) as? CredentialStatus.Filled)?.origin?.let(::hostOf)
    }

    @Test
    fun aCustomRecognizerKeepsItsKeyThroughTheUpgrade() = assertEquals(
        "asr.example.com",
        upgradedKey(
            """{"asr_provider":"custom","asr_endpoint":"https://asr.example.com/v1","asr_token":"key-1234"}""",
            CUSTOM
        )
    )

    @Test
    fun aRelayAddressKeepsItsKeyThroughTheUpgrade() = assertEquals(
        "relay.example.com",
        upgradedKey(
            """{"asr_provider":"openai","asr_endpoint":"https://relay.example.com/v1","asr_token":"key-1234"}""",
            OPENAI
        )
    )

    @Test
    fun aFactoryAddressKeepsItsKeyThroughTheUpgrade() = assertEquals(
        "api.openai.com",
        upgradedKey("""{"asr_provider":"openai","asr_token":"key-1234"}""", OPENAI)
    )

    private val customVoice = """{"voice_input":{"asr_provider":"custom",
        "asr_endpoint":"https://asr.example.com/v1","asr_token":"key-1234"}}"""

    private fun released(sending: SendingRules = releasedSendingRules(context)) = LegacyFixture(
        preferences = settings.raw(),
        sending = sending,
        store = { key, oldAddress, secret -> saveReleasedSecret(editor, settings, key, oldAddress, secret) }
    )

    private fun aDamagedFileDoesNotLoseTheKey(name: String) {
        val old = released()
        try {
            old.preferences(customVoice)
            old.write("$name", "{")

            old.run()

            assertTrue(editor.status(CUSTOM) is CredentialStatus.Filled)
        } finally {
            old.delete()
        }
    }

    @Test
    fun aDamagedDeviceSettingsFileDoesNotLoseTheKey() = aDamagedFileDoesNotLoseTheKey("android-settings.json")

    @Test
    fun aDamagedFeedbackFileDoesNotLoseTheKey() = aDamagedFileDoesNotLoseTheKey("keyboard-feedback.json")

    @Test
    fun aKeyWaitsForTheSettingsItIsBoundTo() {
        val rules = releasedSendingRules(context)
        var broken = true
        val failingOnce = SettingsRewrite { change ->
            if (broken) error("not stored")
            rules.settings.rewrite(change)
        }
        val old = released(SendingRules(failingOnce, rules.voiceSendsNothing))
        try {
            old.preferences(customVoice)
            old.run()
            assertFalse(old.state.getBoolean("done_SECRETS", false))
            broken = false
            old.run()
            assertTrue(editor.status(CUSTOM) is CredentialStatus.Filled)
        } finally {
            old.delete()
        }
    }

    @Test
    fun aKeyIsBoundToTheAddressTheAppWillUse() {
        custom("https://asr.example.com/v1")

        assertTrue(saveReleasedSecret(editor, settings, CUSTOM, "https://asr.example.com/v2", "key-1234"))

        assertEquals(
            "asr.example.com",
            hostOf((editor.status(CUSTOM) as CredentialStatus.Filled).origin.orEmpty())
        )
    }

    @Test
    fun anAddressThatNoLongerMatchesTheOldOneGetsNoKey() {
        custom("https://other.example.com/v1")

        assertFalse(saveReleasedSecret(editor, settings, CUSTOM, "https://asr.example.com/v1", "key-1234"))

        assertEquals(CredentialStatus.Empty, editor.status(CUSTOM))
    }

    @Test
    fun aServiceWithoutAnAddressStoresNothing() {
        custom("")

        assertFalse(saveReleasedSecret(editor, settings, CUSTOM, "", "key-1234"))

        assertEquals(CredentialStatus.Empty, editor.status(CUSTOM))
    }

    @Test
    fun aKeyTheStoreCouldNotWriteIsAFailureAndNotAKeyWithoutAPlace() {
        val broken = object : SecretCipher {
            override fun seal(plain: ByteArray, context: ByteArray): ByteArray = throw IllegalStateException("locked")

            override fun open(sealed: ByteArray, context: ByteArray) = sealed
        }

        assertThrows(IOException::class.java) {
            saveReleasedSecret(CredentialStore(directory, broken).editor(), settings, OPENAI, "", "key-1234")
        }
    }

    @Test
    fun aKeyAlreadyFilledInTheAppIsKept() {
        assertTrue(saveReleasedSecret(editor, settings, OPENAI, "", "new-9999"))

        assertTrue(saveReleasedSecret(editor, settings, OPENAI, "", "old-1111"))

        assertEquals("9999", (editor.status(OPENAI) as CredentialStatus.Filled).lastFour)
    }

    @Test
    fun anAssistantKeyStaysWithTheAddressItWasCarriedTo() {
        val store = CredentialStore(directory, cipher)
        val old = LegacyFixture(
            preferences = settings.raw(),
            sending = releasedSendingRules(context),
            store = { key, oldAddress, secret ->
                saveReleasedSecret(store.editor(), settings, key, oldAddress, secret)
            }
        )
        try {
            old.preferences("""{"ai_assistant":{"token":"key-1234"}}""")
            old.run()
        } finally {
            old.delete()
        }

        settings.setString("ai_assistant.endpoint_deepseek", "https://proxy.example/v1/chat/completions")

        val id = "ai_assistant.token_deepseek"
        assertTrue(store.revealForTransport(id, "https://api.deepseek.com:443") is Revealed.Value)
        assertEquals(Revealed.OtherOrigin, store.revealForTransport(id, "https://proxy.example:443"))
    }
}
