package app.msime.android.services

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.FakeServer
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRefusal
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.request
import app.msime.android.net.save
import app.msime.android.services.ai.AiOptions
import app.msime.android.services.ai.AiProviders
import app.msime.android.services.ai.ChatProtocol
import app.msime.android.services.cloud.CloudCandidates
import app.msime.android.services.sync.PlainCipher
import app.msime.android.services.sync.S3Config
import app.msime.android.services.sync.S3Store
import app.msime.android.services.sync.WebDavStore
import app.msime.android.services.sync.scratch
import app.msime.android.services.translation.TranslationServices
import app.msime.android.services.translation.translationPreferences
import app.msime.android.services.voice.FakeScheduler
import app.msime.android.services.voice.RecordingSink
import app.msime.android.services.voice.VoiceProblem
import app.msime.android.services.voice.VoiceServices
import app.msime.android.services.voice.VoiceStatus
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.NetworkConsent
import app.msime.android.settings.PolishProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import app.msime.android.testing.FakeContext
import java.security.KeyStore
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NetworkConsentEnforcementTest {
    private val server = FakeServer { it.respond(200, "{}") }
    private val context = FakeContext()
    private val settings = SettingsStore(context)
    private val consent = NetworkConsent(context)
    private val credentials = CredentialStore(scratch(), PlainCipher)
    private val providers = AiProviders(settings, credentials)
    private val notices = NetworkNotices(settings, consent)
    private val direct = Executor { it.run() }
    private val client = NetClient(
        settings = settings,
        gate = NetworkNotices.gate(context, settings) { false },
        deliver = direct,
        log = {},
        userCertificates = { KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) } },
        credentials = CredentialVault(credentials)
    )

    @After
    fun close() {
        client.cancelAll()
        server.close()
    }

    private fun refusedWithoutSendingThenSentOnceAccepted(feature: NetFeature, send: () -> NetResult) {
        assertEquals(NetRefusal.NEEDS_CONSENT, (send() as NetResult.Refused).reason)
        assertEquals(0, server.connections.get())
        assertEquals(listOf(feature), notices.pending())
        notices.accept(notices.offer(feature))
        assertEquals(emptyList<NetFeature>(), notices.pending())
        send()
        assertTrue(server.requests.isNotEmpty())
    }

    @Test
    fun cloudCandidatesStayHomeWithoutARecord() {
        settings.setBool(SettingKeys.GeneralCloudCandidates.STORAGE, true)
        val request = CloudCandidates("${server.url}/request").request("ni", false)
        assertEquals(NetRefusal.NEEDS_CONSENT, (client.execute(request) as NetResult.Refused).reason)
        assertEquals(0, server.connections.get())
        consent.accept(NetFeature.CLOUD.name, listOf(request.destination))
        assertTrue(client.execute(request) is NetResult.Success)
    }

    private fun customAi() {
        providers.setEndpoint("custom", "${server.url}/v1/chat/completions")
        providers.setModel("custom", "m")
        providers.select("custom")
    }

    @Test
    fun aiSuggestionsStayHomeWithoutARecordAndAskAgainForANewAddress() {
        settings.setBool(SettingKeys.AiAssistantEnabled.STORAGE, true)
        customAi()
        fun send() = client.execute(
            ChatProtocol.request(
                providers.current()!!,
                AiOptions.from(settings),
                listOf("ni"),
                "",
                app.msime.android.net.NetTimeouts.TEST,
                NetRequest.TEST_LIMIT,
                connectionTest = false
            )
        )
        refusedWithoutSendingThenSentOnceAccepted(NetFeature.AI, ::send)
        providers.setEndpoint("custom", "http://localhost:${server.port}/v1/chat/completions")
        assertEquals(NetRefusal.NEEDS_CONSENT, (send() as NetResult.Refused).reason)
    }

    private fun translate(provider: String): NetResult {
        val services = TranslationServices(
            preferences = { settings.translationPreferences() },
            account = { null },
            ai = { providers.translationTarget()?.let(::aiTarget) },
            epochMillis = { 0 },
            nonce = { "n" }
        )
        val service = services(provider)!!
        return client.execute(service.request(listOf("你好"), "zh", "en", app.msime.android.net.NetTimeouts.TEST)!!)
    }

    private fun aiTarget(target: app.msime.android.services.ai.AiTarget) =
        app.msime.android.services.translation.AiTranslationTarget(
            target.provider,
            target.address,
            target.headers,
            target.body,
            target.secrets
        )

    private fun translateWith(provider: String) {
        settings.setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
        settings.setString(SettingKeys.TranslationProvider.STORAGE, provider)
    }

    @Test
    fun aSelfHostedTranslatorStaysHomeWithoutARecord() {
        translateWith("custom")
        settings.setString(SettingKeys.CustomTranslationEndpoint.STORAGE, "${server.url}/translate")
        refusedWithoutSendingThenSentOnceAccepted(NetFeature.TRANSLATION) { translate("custom") }
    }

    @Test
    fun agreeingToSendCandidatesDoesNotAgreeToSendWhatIsTypedToTranslate() {
        translateWith("custom")
        settings.setString(SettingKeys.CustomTranslationEndpoint.STORAGE, "${server.url}/translate")
        settings.setBool(SettingKeys.AndroidTranslateBox.STORAGE, true)
        settings.setString(SettingKeys.AndroidTranslateBoxProvider.STORAGE, "custom")
        notices.accept(notices.offer(NetFeature.TRANSLATION))
        assertTrue(notices.agreed(NetFeature.TRANSLATION))
        assertTrue(notices.pending(NetFeature.TYPED_TRANSLATION))
    }

    @Test
    fun translationByAiStaysHomeWithoutARecord() {
        translateWith("ai")
        customAi()
        refusedWithoutSendingThenSentOnceAccepted(NetFeature.TRANSLATION) { translate("ai") }
    }

    @Test
    fun theFixedServicesAreRecordedForTheAddressTheirRequestsGoTo() {
        val services = TranslationServices(
            preferences = { settings.translationPreferences() },
            account = { "1234" },
            ai = { null },
            epochMillis = { 0 },
            nonce = { "n" }
        )
        for (provider in listOf("bilibili", "tencent", "aliyun", "niutrans")) {
            translateWith(provider)
            val sent = services(provider)!!
                .request(listOf("你好"), "zh", "en", app.msime.android.net.NetTimeouts.TEST)!!
            assertEquals(
                provider,
                listOf(sent.destination),
                notices.destinations(NetFeature.TRANSLATION).map {
                    it.key
                }
            )
        }
        assertEquals(
            listOf(CloudCandidates().request("ni", false).destination),
            notices.destinations(NetFeature.CLOUD).map { it.key }
        )
    }

    private fun voice(provider: AsrProvider, address: String) {
        settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, true)
        VoiceSettings(settings).setAsrProvider(provider)
        VoiceSettings(settings).setAsrEndpoint(address)
    }

    private fun services() = VoiceServices(
        VoiceSettings(settings),
        credentials,
        client,
        direct,
        FakeScheduler()
    )

    private fun recognise(): Any {
        val sink = RecordingSink()
        val recognition = services().plan(allowPolish = false).recognizer.open(sink)
        recognition.feed(ByteArray(3200))
        recognition.finish()
        return sink.next()
    }

    private val needsConsent = VoiceStatus.Problem(VoiceProblem.NEEDS_CONSENT)

    private fun voiceStaysHome(provider: AsrProvider, address: String, secret: String) {
        voice(provider, address)
        credentials.save(secret, "k", address)
        assertEquals(needsConsent, recognise())
        assertEquals(0, server.connections.get())
        notices.accept(notices.offer(NetFeature.VOICE))
        recognise()
        assertTrue(server.requests.isNotEmpty())
    }

    @Test
    fun uploadedSpeechStaysHomeWithoutARecord() {
        voiceStaysHome(
            AsrProvider.OPENAI,
            "${server.url}/v1/audio/transcriptions",
            SecretKeys.VoiceInputAsrTokenOpenai.KEY
        )
    }

    @Test
    fun streamedSpeechStaysHomeWithoutARecord() {
        voiceStaysHome(AsrProvider.DOUBAO, "ws://127.0.0.1:${server.port}/asr", SecretKeys.VoiceInputAsrTokenDoubao.KEY)
    }

    @Test
    fun polishingStaysHomeWithoutARecord() {
        voice(AsrProvider.LOCAL, "")
        val voiceSettings = VoiceSettings(settings)
        voiceSettings.setPolishProvider(PolishProvider.DEEPSEEK)
        settings.setString(SettingKeys.VoiceInputPolishEndpoint.STORAGE, "${server.url}/v1/chat/completions")
        settings.setBool(SettingKeys.VoiceInputPolishText.STORAGE, true)
        credentials.save(
            SecretKeys.VoiceInputPolishTokenDeepseek.KEY,
            "p",
            "${server.url}/v1/chat/completions"
        )
        fun polish(): String {
            val answers = LinkedBlockingQueue<String>()
            services().plan(allowPolish = true).polisher!!.polish("原文") { answers.add(it) }
            return requireNotNull(answers.poll(5, TimeUnit.SECONDS))
        }
        assertEquals("原文", polish())
        assertEquals(0, server.connections.get())
        notices.accept(notices.offer(NetFeature.VOICE))
        polish()
        assertTrue(server.requests.isNotEmpty())
    }

    private fun webDav() {
        settings.setBool(SettingKeys.SyncEnabled.STORAGE, true)
        settings.setString(SettingKeys.SyncBackend.STORAGE, "webdav")
        settings.setString(SettingKeys.SyncWebdavUrl.STORAGE, "${server.url}/dav")
    }

    @Test
    fun syncStaysHomeWithoutARecordAndItsConnectionTestStillRuns() {
        webDav()
        val store = WebDavStore.create("${server.url}/dav", "u", "msime-android", client::execute)!!
        store.test()
        assertTrue(server.requests.isNotEmpty())
        val tested = server.requests.size
        store.list("")
        assertEquals(tested, server.requests.size)
        assertEquals(listOf(NetFeature.SYNC), notices.pending())
        notices.accept(notices.offer(NetFeature.SYNC))
        store.list("")
        assertTrue(server.requests.size > tested)
    }

    @Test
    fun anObjectStoreIsRecordedForTheHostItsRequestsGoTo() {
        settings.setBool(SettingKeys.SyncEnabled.STORAGE, true)
        settings.setString(SettingKeys.SyncBackend.STORAGE, "s3")
        settings.setString(SettingKeys.SyncS3Endpoint.STORAGE, "https://objects.example")
        settings.setString(SettingKeys.SyncS3Bucket.STORAGE, "bucket")
        for (pathStyle in listOf(true, false)) {
            settings.setBool(SettingKeys.SyncS3PathStyle.STORAGE, pathStyle)
            val sent = mutableListOf<NetRequest>()
            val config = S3Config("https://objects.example", "bucket", "auto", pathStyle)
            S3Store.create(
                config,
                listOf("msime"),
                {
                    sent.add(it)
                    NetResult.Cancelled
                },
                { 0L }
            )!!.list("")
            assertEquals(
                listOf(sent.single().destination),
                notices.destinations(NetFeature.SYNC).map { it.key }
            )
        }
    }

    @Test
    fun whatStartsOnAButtonNeedsNoRecord() {
        for (feature in listOf(NetFeature.UPDATE, NetFeature.DOWNLOAD)) {
            assertTrue(client.execute(request(server.url, feature)) is NetResult.Success)
        }
        assertTrue(client.execute(request(server.url, connectionTest = true)) is NetResult.Success)
    }
}
