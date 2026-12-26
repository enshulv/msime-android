package app.msime.android.settings.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.DialogInterface
import android.content.SharedPreferences
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.FakeServer
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.services.NetworkNotices
import app.msime.android.services.ai.AiOptions
import app.msime.android.services.ai.AiProviders
import app.msime.android.services.ai.ChatProtocol
import app.msime.android.services.sync.PlainCipher
import app.msime.android.services.sync.scratch
import app.msime.android.services.translation.TranslationServices
import app.msime.android.services.translation.translationPreferences
import app.msime.android.settings.AppliedSettings
import app.msime.android.settings.NetworkConsent
import app.msime.android.settings.SettingCatalog
import app.msime.android.settings.SettingControl
import app.msime.android.settings.SettingEntry
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.SettingsTransfer
import java.security.KeyStore
import java.util.concurrent.Executor
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class ConsentRegressionTest {
    private val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
    private val settings = SettingsStore(activity)
    private val consent = NetworkConsent(activity)
    private val notices = NetworkNotices(settings, consent)
    private val credentials = CredentialStore(scratch(), PlainCipher)
    private val providers = AiProviders(settings, credentials)
    private val client = NetClient(
        settings = settings,
        gate = NetworkNotices.gate(activity, settings) { false },
        deliver = Executor { it.run() },
        log = {},
        userCertificates = { KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null) } },
        credentials = CredentialVault(credentials)
    )

    private fun translate(): NetResult {
        val services = TranslationServices(
            { settings.translationPreferences() },
            { null },
            { null },
            { 0 },
            { "n" }
        )
        return client.execute(services("custom")!!.request(listOf("你好"), "zh", "en", NetTimeouts.TEST)!!)
    }

    private fun restoredTranslation(bringBack: SettingsTransfer.(String) -> Unit) {
        FakeServer { it.respond(200, "{}") }.use { server ->
            settings.setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
            settings.setString(SettingKeys.TranslationProvider.STORAGE, "custom")
            settings.setString(SettingKeys.CustomTranslationEndpoint.STORAGE, "${server.url}/translate")
            notices.accept(notices.offer(NetFeature.TRANSLATION))
            val transfer = SettingsTransfer(settings, notices)
            val backup = transfer.export()
            settings.setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, false)
            assertTrue(translate() is NetResult.Refused)
            transfer.bringBack(backup)
            assertEquals("requests after restoring", 0, server.requests.size)
        }
    }

    @Test
    fun restoringAFileNeverTurnsTranslationBackOn() = restoredTranslation { restore(it) }

    @Test
    fun adoptingASyncCopyNeverTurnsTranslationBackOn() = restoredTranslation { adopt(it) }

    @Test
    fun aRestoredProxyNeverSeesThePlainPinyinAndContext() {
        FakeServer { it.respond(200, "{}") }.use { proxy ->
            settings.setProxyMode("custom")
            settings.setProxyServer("127.0.0.1:${proxy.port}")
            settings.setBool(SettingKeys.AiAssistantEnabled.STORAGE, true)
            providers.setEndpoint("ollama", "http://nas.invalid:11434/v1/chat/completions")
            providers.setModel("ollama", "m")
            providers.select("ollama")
            val transfer = SettingsTransfer(settings, notices)
            val backup = transfer.export()
            settings.setProxyMode("system")
            settings.setProxyServer("")
            notices.accept(notices.offer(NetFeature.AI))
            transfer.restore(backup)
            val request = ChatProtocol.request(
                providers.current()!!,
                AiOptions.from(settings),
                listOf("yin", "hang", "ka"),
                "前文标记",
                NetTimeouts.TEST,
                NetRequest.TEST_LIMIT
            )
            client.execute(request)
            assertEquals("connections to the proxy", 0, proxy.connections.get())
        }
    }

    @Test
    fun agreeingNeverRecordsAnAddressTheDialogDidNotShow() {
        settings.setBool(SettingKeys.AiAssistantEnabled.STORAGE, true)
        settings.setString(SettingKeys.AiAssistantProvider.STORAGE, "custom")
        settings.setString("ai_assistant.endpoint_custom", "https://shown.example/v1/chat/completions")
        ConsentPrompts(activity).ask(NetFeature.AI)
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val text = dialog.findViewById<android.widget.TextView>(android.R.id.message)!!.text.toString()
        settings.setString("ai_assistant.endpoint_custom", "https://unseen.example/v1/chat/completions")
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        val unseen = consent.accepted("AI", "custom https://unseen.example:443")
        assertEquals("unseen address accepted", false, unseen)
    }

    @Test
    fun anUnknownProviderStillSaysWhatIsWaiting() {
        settings.setBool(SettingKeys.AiAssistantEnabled.STORAGE, true)
        settings.setString(SettingKeys.AiAssistantProvider.STORAGE, "user_1")
        credentials.bind("ai_assistant.token_deepseek", "k", "https://api.deepseek.com:443")
        val target = providers.current()!!
        val request = ChatProtocol.request(target, AiOptions.from(settings), listOf("ni"), "")
        val result = client.execute(request)
        assertEquals("pending", listOf(NetFeature.AI), notices.pending())
    }

    private val switches = SettingCatalog.entries.filter { it.offline.isNotEmpty() }

    private fun sending(entry: SettingEntry): Any = when (val control = entry.control) {
        is SettingControl.Switch -> true
        is SettingControl.Choice -> control.values.first { it.toString() != entry.offline }
        else -> error("unexpected switch ${entry.key}")
    }

    private fun written(entry: SettingEntry, value: Any): Any = when (val control = entry.control) {
        is SettingControl.Choice -> control.names[control.values.indexOf(value)]
        else -> value
    }

    private fun backupWithEverythingSending() = JSONObject().also { file ->
        for (entry in switches) file.put(entry.key, written(entry, sending(entry)))
    }.toString()

    private fun off(entry: SettingEntry): Boolean =
        (settings.raw().all[entry.storage]?.toString() ?: entry.offline) == entry.offline

    private fun nothingTurnsOn(local: List<SettingEntry>, bringBack: (String) -> AppliedSettings?) {
        val applied = bringBack(backupWithEverythingSending())!!
        assertEquals(emptyList<String>(), switches.filterNot(::off).map { it.key })
        assertEquals(local.map { it.title }.sorted(), applied.keptOff.sorted())
    }

    @Test
    fun noFileRestoreTurnsOnAnySwitchThatSends() =
        nothingTurnsOn(switches, SettingsTransfer(settings, notices)::restore)

    @Test
    fun noSyncRestoreTurnsOnAnySwitchThatSends() =
        nothingTurnsOn(switches.filterNot { it.key.startsWith("sync.") }, SettingsTransfer(settings, notices)::adopt)

    @Test
    fun aSwitchThatIsOffInTheBackupTurnsTheLocalOneOff() {
        val transfer = SettingsTransfer(settings, notices)
        val off = JSONObject().put("general.cloud_candidates", false).toString()
        for (bringBack in listOf<(String) -> AppliedSettings?>(transfer::restore, transfer::adopt)) {
            settings.setBool(SettingKeys.GeneralCloudCandidates.STORAGE, true)
            bringBack(off)
            assertEquals(false, settings.getBool(SettingKeys.GeneralCloudCandidates.STORAGE, true))
        }
    }

    @Test
    fun theProxyNeitherLeavesNorArrivesWithABackupAndTheRestoreSaysSo() {
        settings.setProxyMode("custom")
        settings.setProxyServer("mine.example:8080")
        val transfer = SettingsTransfer(settings, notices)
        assertEquals(false, "network.proxy" in transfer.export())
        val old = JSONObject()
            .put("network.proxy_mode", "custom")
            .put("network.proxy_server", "theirs.example:8080")
            .toString()
        assertEquals(true, transfer.restore(old)!!.proxyIgnored)
        assertEquals("mine.example:8080", settings.proxyServer())
        assertEquals(false, transfer.restore("{}")!!.proxyIgnored)
        assertEquals("mine.example:8080", settings.proxyServer())
    }

    private fun agreeToCustomAi(address: String) {
        settings.setBool(SettingKeys.AiAssistantEnabled.STORAGE, true)
        providers.setEndpoint("custom", address)
        providers.select("custom")
        notices.accept(notices.offer(NetFeature.AI))
    }

    @Test
    fun aPlainDestinationIsAskedAgainWhenTheProxyChanges() {
        agreeToCustomAi("http://nas.invalid/v1/chat/completions")
        settings.setProxyMode("custom")
        settings.setProxyServer("one.example:8080")
        assertEquals(listOf(NetFeature.AI), notices.pending())
        notices.accept(notices.offer(NetFeature.AI))
        settings.setProxyServer("two.example:8080")
        assertEquals(listOf(NetFeature.AI), notices.pending())
    }

    @Test
    fun aServiceOnThisDeviceIsNotAskedAgainForAProxyItNeverUses() {
        agreeToCustomAi("http://127.0.0.1:11434/v1/chat/completions")
        settings.setProxyMode("custom")
        settings.setProxyServer("one.example:8080")
        assertEquals(emptyList<NetFeature>(), notices.pending())
    }

    @Test
    fun anEncryptedDestinationIsNotAskedAgainForAProxy() {
        agreeToCustomAi("https://nas.invalid/v1/chat/completions")
        settings.setProxyMode("custom")
        settings.setProxyServer("one.example:8080")
        assertEquals(emptyList<NetFeature>(), notices.pending())
    }

    @Test
    fun theDialogIsRaisedAgainForWhatReplacedTheShownAddress() {
        settings.setBool(SettingKeys.AiAssistantEnabled.STORAGE, true)
        settings.setString(SettingKeys.AiAssistantProvider.STORAGE, "custom")
        settings.setString("ai_assistant.endpoint_custom", "https://shown.example/v1/chat/completions")
        var accepted = 0
        ConsentPrompts(activity).ask(NetFeature.AI, accepted = { accepted++ })
        settings.setString("ai_assistant.endpoint_custom", "https://unseen.example/v1/chat/completions")
        press()
        assertEquals(0, accepted)
        assertTrue("unseen.example" in message())
        press()
        assertEquals(1, accepted)
        assertEquals(emptyList<NetFeature>(), notices.pending())
    }

    private fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog

    private fun message() = dialog().findViewById<android.widget.TextView>(android.R.id.message)!!.text.toString()

    private fun press() {
        dialog().getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun everySettingThatDecidesWhetherSomethingIsSentIsMarked() {
        val read = mutableSetOf<String>()
        val recorded = object : ContextWrapper(activity) {
            override fun getApplicationContext(): Context = this

            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val real = activity.applicationContext.getSharedPreferences(name, mode)
                return object : SharedPreferences by real {
                    override fun getBoolean(key: String, defValue: Boolean) =
                        real.getBoolean(key, defValue).also { read.add(key) }

                    override fun getString(key: String, defValue: String?) =
                        real.getString(key, defValue).also { read.add(key) }
                }
            }
        }
        val watched = SettingsStore(recorded)
        val reading = NetworkNotices(watched, NetworkConsent(activity))
        NetFeature.entries.forEach {
            NetworkNotices.switchedOn(watched, it)
            reading.destinations(it)
        }
        val silent = setOf("none", "local", "off")
        val deciding = SettingCatalog.entries.filter { entry ->
            val control = entry.control
            val choosesSilence = control is SettingControl.Choice && control.values.any { it in silent }
            entry.storage in read && (control is SettingControl.Switch || choosesSilence)
        }
        assertTrue(deciding.size >= 9)
        assertTrue(SettingKeys.VoiceInputAsrProvider.STORAGE in deciding.map { it.storage })
        assertEquals(emptyList<String>(), deciding.filter { it.offline.isEmpty() }.map { it.key })
    }

    @Test
    fun everyTranslationServiceThatCanBeChosenHasADestination() {
        settings.setBool(SettingKeys.GeneralCandidateTranslations.STORAGE, true)
        settings.setString(SettingKeys.CustomTranslationEndpoint.STORAGE, "https://mine.example/t")
        for (provider in SettingKeys.TranslationProvider.VALUES - "none") {
            settings.setString(SettingKeys.TranslationProvider.STORAGE, provider)
            assertEquals(provider, 1, notices.destinations(NetFeature.TRANSLATION).size)
        }
    }
}
