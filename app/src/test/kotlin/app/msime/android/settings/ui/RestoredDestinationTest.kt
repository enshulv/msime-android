package app.msime.android.settings.ui

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.Endpoint
import app.msime.android.net.FakeServer
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.services.BILIBILI_ADDRESS
import app.msime.android.services.NetworkNotices
import app.msime.android.services.ai.AiOptions
import app.msime.android.services.ai.AiProviders
import app.msime.android.services.ai.ChatProtocol
import app.msime.android.services.sync.PlainCipher
import app.msime.android.services.sync.scratch
import app.msime.android.services.translation.TranslationServices
import app.msime.android.services.translation.translationPreferences
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.NetworkConsent
import app.msime.android.settings.PolishProvider
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import app.msime.android.settings.VoiceSettings
import java.security.KeyStore
import java.util.concurrent.Executor
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class RestoredDestinationTest {
    private val context = RuntimeEnvironment.getApplication()
    private val settings = SettingsStore(context)
    private val notices = NetworkNotices(settings, NetworkConsent(context))
    private val credentials = CredentialStore(scratch(), PlainCipher)
    private val providers = AiProviders(settings, credentials)
    private val transfer = SettingsTransfer(settings, notices)
    private val client = NetClient(
        settings = settings,
        gate = NetworkNotices.gate(context, settings) { false },
        deliver = Executor { it.run() },
        log = {},
        userCertificates = { KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) } },
        credentials = CredentialVault(credentials)
    )

    private fun agree(feature: NetFeature) = assertEquals(true, notices.accept(notices.offer(feature)))

    private fun hosts(feature: NetFeature) = notices.destinations(feature).map { it.host }

    private fun translate(): NetResult {
        val services = TranslationServices({ settings.translationPreferences() }, { null }, { null }, { 0 }, { "n" })
        return client.execute(services("custom")!!.request(listOf("你好"), "zh", "en", NetTimeouts.TEST)!!)
    }

    private fun translationMovesBack(bringBack: SettingsTransfer.(String) -> Unit) {
        FakeServer { it.respond(200, "{}") }.use { server ->
            settings.setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
            settings.setString(SettingKeys.TranslationProvider.STORAGE, "custom")
            settings.setString(SettingKeys.CustomTranslationEndpoint.STORAGE, "${server.url}/translate")
            val backup = transfer.export()
            settings.setString(SettingKeys.TranslationProvider.STORAGE, "bilibili")
            settings.setBool(SettingKeys.GeneralEnglishCandidateTranslations.STORAGE, true)
            settings.setString(SettingKeys.TranslationEnglishProvider.STORAGE, "custom")
            agree(NetFeature.TRANSLATION)
            settings.setBool(SettingKeys.GeneralEnglishCandidateTranslations.STORAGE, false)
            transfer.bringBack(backup)
            val pending = notices.pending()
            translate()
            assertEquals("requests to a place the restore switched to", 0, server.requests.size)
            assertEquals(listOf(NetFeature.TRANSLATION), pending)
        }
    }

    @Test
    fun aFileThatMovesTranslationElsewhereAsksAgain() = translationMovesBack { restore(it) }

    @Test
    fun aSyncCopyThatMovesTranslationElsewhereAsksAgain() = translationMovesBack { adopt(it) }

    @Test
    fun aFileThatHandsTheRecordingToThePolisherAsksAgain() {
        val voice = VoiceSettings(settings)
        settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, true)
        voice.setPolishProvider(PolishProvider.SILICONFLOW)
        settings.setBool(SettingKeys.VoiceInputPolishText.STORAGE, true)
        voice.setAsrProvider(AsrProvider.SILICONFLOW)
        val backup = transfer.export()
        voice.setAsrProvider(AsrProvider.OPENAI)
        agree(NetFeature.VOICE)
        transfer.restore(backup)
        assertEquals(listOf(NetFeature.VOICE), notices.pending())
    }

    private fun ai(address: String) {
        settings.setBool(SettingKeys.AiAssistantEnabled.STORAGE, true)
        providers.setEndpoint("custom", address)
        providers.setModel("custom", "m")
        providers.select("custom")
    }

    @Test
    fun aFileThatMovesAiBackFromAnUnconfirmedAddressAsksAgain() {
        ai("https://old.example/v1/chat/completions")
        val backup = transfer.export()
        agree(NetFeature.AI)
        ai("https://new.example/v1/chat/completions")
        transfer.restore(backup)
        assertEquals(listOf(NetFeature.AI), notices.pending())
    }

    @Test
    fun controlTheSameDestinationGoesOnAfterARestore() {
        ai("https://same.example/v1/chat/completions")
        agree(NetFeature.AI)
        transfer.restore(transfer.export())
        assertEquals(emptyList<NetFeature>(), notices.pending())
    }

    @Test
    fun controlAPlainDestinationAgreedWithItsProxyIsReached() {
        FakeServer { it.respond(200, "{}") }.use { proxy ->
            settings.setProxyMode("custom")
            settings.setProxyServer("127.0.0.1:${proxy.port}")
            ai("http://nas.invalid:11434/v1/chat/completions")
            agree(NetFeature.AI)
            val request = ChatProtocol.request(
                providers.current()!!,
                AiOptions.from(settings),
                listOf("ni"),
                "",
                NetTimeouts.TEST,
                NetRequest.TEST_LIMIT
            )
            client.execute(request)
            assertEquals(1, proxy.requests.size)
        }
    }

    @Test
    fun agreeingToSendTextToAServiceDoesNotCoverRecordings() {
        val voice = VoiceSettings(settings)
        settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, true)
        voice.setPolishProvider(PolishProvider.SILICONFLOW)
        settings.setBool(SettingKeys.VoiceInputPolishText.STORAGE, true)
        voice.setAsrProvider(AsrProvider.OPENAI)
        agree(NetFeature.VOICE)
        voice.setAsrProvider(AsrProvider.SILICONFLOW)
        assertEquals(listOf(NetFeature.VOICE), notices.pending())
    }

    @Test
    fun aPlainAddressOnTheIpv6LoopbackIsNotTiedToTheProxy() {
        ai("http://[::1]:11434/v1/chat/completions")
        agree(NetFeature.AI)
        settings.setProxyMode("custom")
        settings.setProxyServer("one.example:8080")
        assertEquals(emptyList<NetFeature>(), notices.pending())
    }

    @Test
    fun aRestoreThatOnlyTakesAwayAsksNothingAgain() {
        settings.setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
        settings.setString(SettingKeys.TranslationProvider.STORAGE, "bilibili")
        val backup = transfer.export()
        settings.setBool(SettingKeys.GeneralEnglishCandidateTranslations.STORAGE, true)
        settings.setString(SettingKeys.TranslationEnglishProvider.STORAGE, "custom")
        settings.setString(SettingKeys.CustomTranslationEndpoint.STORAGE, "https://mine.example/t")
        agree(NetFeature.TRANSLATION)
        transfer.restore(backup)
        assertEquals(listOf(Endpoint.userSupplied(BILIBILI_ADDRESS)!!.host), hosts(NetFeature.TRANSLATION))
        assertEquals(emptyList<NetFeature>(), notices.pending())
    }

    @Test
    fun aRestoreNamesTheNetworkFeaturesItTurnedOff() {
        val backup = JSONObject().put("general.cloud_candidates", false).toString()
        settings.setBool(SettingKeys.GeneralCloudCandidates.STORAGE, true)
        val title = SettingCatalog.entries.first { it.storage == SettingKeys.GeneralCloudCandidates.STORAGE }.title
        assertEquals(listOf(title), transfer.adopt(backup)!!.turnedOff)
    }
}
