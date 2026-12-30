package app.msime.android.settings

import app.msime.android.testing.FakeContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSettingsTest {
    private val store = SettingsStore(FakeContext())
    private val voice = VoiceSettings(store)

    @Test
    fun everythingThatGoesOnlineStartsOff() {
        assertFalse(voice.enabled)
        assertFalse(voice.polishEnabled)
        assertEquals(AsrProvider.LOCAL, voice.asrProvider)
        assertEquals(PolishProvider.DEEPSEEK, voice.polishProvider)
        assertEquals("zh-cn", voice.language)
        assertEquals("disabled", voice.polishThinking)
        assertEquals("cleanup", voice.promptId)
        assertTrue(voice.startSound)
        assertTrue(voice.endSound)
        assertTrue(voice.startVibration)
        assertTrue(voice.inlinePreedit)
        assertTrue(voice.holdLock)
        assertNull(voice.doubaoAuthMode)
    }

    @Test
    fun providerIdsMatchTheContractValues() {
        assertEquals(SettingKeys.VoiceInputAsrProvider.VALUES.toSet(), AsrProvider.values().map { it.id }.toSet())
        assertEquals(SettingKeys.VoiceInputPolishProvider.VALUES.toSet(), PolishProvider.values().map { it.id }.toSet())
    }

    @Test
    fun endpointAndModelFollowTheProviderUntilTheUserChangesThem() {
        voice.setAsrProvider(AsrProvider.OPENAI)
        assertEquals("https://api.openai.com/v1/audio/transcriptions", voice.asrEndpoint)
        assertEquals("whisper-1", voice.asrModel)
        voice.setAsrProvider(AsrProvider.GROQ)
        assertEquals("https://api.groq.com/openai/v1/audio/transcriptions", voice.asrEndpoint)
        assertEquals("whisper-large-v3-turbo", voice.asrModel)
    }

    @Test
    fun choosingMiniMaxFillsInItsAddressAndModel() {
        voice.setAsrProvider(AsrProvider.MINIMAX)
        assertEquals("https://api.minimax.cn/v1/speech_to_text", voice.asrEndpoint)
        assertEquals("asr-1.0", voice.asrModel)
    }

    @Test
    fun aChangedEndpointOrModelSurvivesSwitching() {
        voice.setAsrProvider(AsrProvider.OPENAI)
        voice.setAsrEndpoint("https://my.host/v1/audio/transcriptions")
        voice.setAsrModel("my-model")
        voice.setAsrProvider(AsrProvider.GROQ)
        assertEquals("https://my.host/v1/audio/transcriptions", voice.asrEndpoint)
        assertEquals("my-model", voice.asrModel)
    }

    @Test
    fun aDefaultOfAnyProviderCountsAsUnchanged() {
        voice.setAsrProvider(AsrProvider.OPENAI)
        voice.setAsrEndpoint("https://api.siliconflow.cn/v1/audio/transcriptions")
        voice.setAsrProvider(AsrProvider.ZHIPU)
        assertEquals("https://open.bigmodel.cn/api/paas/v4/audio/transcriptions", voice.asrEndpoint)
    }

    @Test
    fun switchingToCustomClearsADefaultAddress() {
        voice.setAsrProvider(AsrProvider.OPENAI)
        voice.setAsrProvider(AsrProvider.CUSTOM)
        assertEquals("", voice.asrEndpoint)
        assertEquals("", voice.asrModel)
    }

    @Test
    fun aClearedEndpointStaysEmptyAndAClearedModelMeansTheDefault() {
        voice.setAsrProvider(AsrProvider.OPENAI)
        voice.setAsrEndpoint("")
        voice.setAsrModel("")
        assertEquals("", voice.asrEndpoint)
        assertEquals("whisper-1", voice.asrModel)
    }

    @Test
    fun polishEndpointAndModelFollowTheProviderToo() {
        assertEquals("https://api.deepseek.com/chat/completions", voice.polishEndpoint)
        voice.setPolishProvider(PolishProvider.OPENAI)
        assertEquals("https://api.openai.com/v1/chat/completions", voice.polishEndpoint)
        assertEquals("gpt-4o-mini", voice.polishModel)
        voice.setPolishModel("")
        assertEquals("gpt-4o-mini", voice.polishModel)
    }

    @Test
    fun anEmptyResourceIdFallsBackToTheDefault() {
        store.setString(SettingKeys.VoiceInputAsrResourceId.STORAGE, " ")
        assertEquals("volc.seedasr.sauc.duration", voice.resourceId)
    }

    @Test
    fun everyVoiceSettingIsOnTheVoicePageAndBothNetworkSwitchesExplainThemselvesFirst() {
        val hardwareShortcuts = listOf("ctrl_f9", "ctrl_win", "ralt", "rctrl_ralt").map { "voice_input.hotkey_$it" }
        val (hotkeys, entries) = SettingCatalog.entries.filter { it.key.startsWith("voice_input.") }
            .partition { it.key in hardwareShortcuts }
        assertEquals(hardwareShortcuts, hotkeys.map { it.key }.sorted())
        assertTrue(hotkeys.none { it.page == SettingPage.VOICE })
        assertTrue(entries.all { it.page == SettingPage.VOICE })
        assertEquals(
            listOf("voice_input.polish_text", "voice_input.voice_input"),
            entries.filter { it.notice.isNotEmpty() }.map { it.key }.sorted()
        )
    }
}
