package app.msime.android.upgrade

import app.msime.android.settings.SettingKeys
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val SECRET = "sk-example-1234"

@RunWith(RobolectricTestRunner::class)
class LegacyVoiceTest {
    private val old = LegacyFixture()

    @After
    fun tearDown() = old.delete()

    private fun voice(body: String) = old.preferences("""{"voice_input":$body}""")

    private fun imported(): Map<String, Any?> {
        old.upgrade().importSettings()
        return old.settings.all
    }

    private fun keptOff(storage: String) = "kept_off:$storage"

    private fun saved(): List<Triple<String, String, String>> {
        old.run()
        return old.saved
    }

    @Test
    fun theOldVoiceDefaultsAreWritten() {
        old.preferences("""{}""")

        val settings = imported()

        assertEquals(true, settings["voice_input.voice_input"])
        assertEquals("local", settings["voice_input.asr_provider"])
        assertEquals(false, settings["voice_input.polish_text"])
    }

    @Test
    fun aServiceTheUserSetUpComesOverWithItsAddressAndModel() {
        voice(
            """{"enabled":false,"asr_provider":"custom","asr_endpoint":"https://asr.example.com/v1","asr_model":"m",
            "polish_enabled":true,"polish_provider":"kimi","polish_endpoint":""}"""
        )

        val settings = imported()

        assertEquals(false, settings["voice_input.voice_input"])
        assertEquals("custom", settings["voice_input.asr_provider"])
        assertEquals("https://asr.example.com/v1", settings["voice_input.asr_endpoint"])
        assertEquals("m", settings["voice_input.asr_model"])
        assertEquals(true, settings["voice_input.polish_text"])
        assertEquals(emptySet<String>(), old.upgrade().unsupported())
        assertEquals("moonshot", settings["voice_input.polish_provider"])
    }

    @Test
    fun anotherServicesFactoryAddressIsNotKept() {
        voice(
            """{"asr_provider":"openai","asr_endpoint":"wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async"}"""
        )

        assertFalse(imported().containsKey("voice_input.asr_endpoint"))
    }

    @Test
    fun aRenamedPolishServiceAtAnotherHostAndAnUnknownRecognizerAreListed() {
        voice(
            """{"asr_provider":"gemini","asr_endpoint":"https://g.example","polish_provider":"qwen",
            "polish_endpoint":"https://proxy.example/v1"}"""
        )

        val settings = imported()

        assertFalse(settings.containsKey("voice_input.asr_provider"))
        assertFalse(settings.containsKey("voice_input.asr_endpoint"))
        assertFalse(settings.containsKey("voice_input.polish_provider"))
        assertEquals(
            setOf("asr:gemini", "polish:qwen", keptOff(SettingKeys.VoiceInputVoiceInput.STORAGE)),
            old.upgrade().unsupported()
        )
    }

    @Test
    fun theCurrentServiceTokenWinsAndOtherServicesKeepTheirs() {
        voice(
            """{"asr_provider":"openai","asr_token":"$SECRET","asr_tokens":{"openai":"stale","groq":"g-key"},
            "asr_app_key":"app","polish_provider":"deepseek","polish_token":"","polish_tokens":{"deepseek":"d","kimi":"k"}}"""
        )

        assertEquals(
            setOf(
                Triple("voice_input.asr_token_openai", "", SECRET),
                Triple("voice_input.asr_token_groq", "", "g-key"),
                Triple("voice_input.asr_app_key", "", "app"),
                Triple("voice_input.polish_token_deepseek", "", "d"),
                Triple("voice_input.polish_token_moonshot", "", "k")
            ),
            saved().toSet()
        )
    }

    @Test
    fun theOldAddressTravelsWithTheCurrentServiceKey() {
        voice("""{"asr_provider":"custom","asr_endpoint":"https://asr.example.com/v1","asr_token":"$SECRET"}""")

        assertEquals(listOf(Triple("voice_input.asr_token_custom", "https://asr.example.com/v1", SECRET)), saved())
    }

    @Test
    fun aCustomSlotThatIsNotInUseCannotBeStored() {
        voice("""{"asr_provider":"openai","asr_tokens":{"custom":"$SECRET"}}""")

        assertEquals(emptyList<Triple<String, String, String>>(), saved())
        assertEquals(
            setOf(
                "secret:voice_input.asr_token_custom",
                keptOff(SettingKeys.VoiceInputVoiceInput.STORAGE) + "@openai"
            ),
            old.upgrade().unsupported()
        )
    }

    @Test
    fun translationAndAssistantKeysAreStoredAndWhatStaysOffIsListed() {
        old.preferences(
            """{"tencent_tmt":{"secret_id":"i","secret_key":"k"},
            "aliyun_translation":{"access_key_id":"a","access_key_secret":"s"},
            "niutrans":{"app_id":"n","apikey":""},"ai_assistant":{"enabled":true,"token":"$SECRET"}}"""
        )

        assertEquals(
            listOf(
                "tencent_tmt.secret_id",
                "tencent_tmt.secret_key",
                "aliyun_mt.secret_id",
                "aliyun_mt.secret_key",
                "niutrans.app_id",
                "ai_assistant.token_deepseek"
            ),
            saved().map { it.first }
        )
        assertEquals(
            setOf("feature:translation", keptOff(SettingKeys.AiAssistantEnabled.STORAGE)),
            old.upgrade().unsupported()
        )
    }

    @Test
    fun aLocalRecognizerNeedsItsModelAgain() {
        File(old.files, "voice-models/m").mkdirs()
        voice("""{"asr_provider":"local"}""")

        old.run()

        assertTrue("voice_models:1" in old.upgrade().unsupported())
    }

    @Test
    fun aRefusedKeyIsListedAndNeverWrittenAnywhere() {
        voice("""{"asr_provider":"openai","asr_token":"$SECRET"}""")
        old.accepts = false

        old.run()

        assertTrue("secret:voice_input.asr_token_openai" in old.upgrade().unsupported())
        assertFalse(SECRET in old.state.all.toString())
        assertFalse(SECRET in old.settings.all.toString())
        assertFalse(old.cache.walk().filter { it.isFile }.any { SECRET in it.readText() })
    }

    @Test
    fun aFailingStoreLeavesNoKeyInTheResultAndTriesAgain() {
        voice("""{"asr_provider":"openai","asr_token":"$SECRET"}""")
        old.failure = IllegalStateException("cannot seal $SECRET")

        val upgrade = old.run()

        assertEquals(setOf(Category.SECRETS), upgrade.failures().keys)
        assertFalse(SECRET in old.state.all.toString())
        old.failure = null

        assertEquals(emptyMap<Category, String>(), old.run().failures())
        assertEquals(1, old.saved.size)
    }
}
