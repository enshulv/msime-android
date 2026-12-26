package app.msime.android.ime

import android.content.Intent
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import app.msime.android.R
import app.msime.android.core.AssetInstaller
import app.msime.android.core.MsimeEngine
import app.msime.android.data.BundledDictionaries
import app.msime.android.engine.EngineScheme
import app.msime.android.engine.loadConversionTables
import app.msime.android.net.Endpoint
import app.msime.android.net.FakeServer
import app.msime.android.net.NetFeature
import app.msime.android.net.destinationOf
import app.msime.android.privacy.PrivacyGate
import app.msime.android.services.NetworkNotices
import app.msime.android.services.cloud.CloudCandidates
import app.msime.android.settings.NetworkConsent
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ui.ExternalEntries
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class OnlineSuggestionsTest {
    private val server = FakeServer {
        if (it.request.method == "POST") {
            it.respond(200, """{"choices":[{"message":{"content":"{\"candidates\":[{\"text\":\"联想词\"}]}"}}]}""")
        } else {
            it.respond(200, """["SUCCESS",[["x",["测试云词"]]]]""")
        }
    }
    private val context = RuntimeEnvironment.getApplication()
    private val settings = SettingsStore(context)
    private val privacy = PrivacyGate()
    private val engine = MsimeEngine()
    private var redraws = 0
    private val online = OnlineSuggestions(
        context = context,
        engine = { engine },
        privacy = privacy,
        settings = settings,
        changed = { redraws++ },
        cloud = CloudCandidates("${server.url}/request")
    ) { MsimeEngine.MODE_CHINESE }

    @Before
    fun load() {
        BundledDictionaries.open(engine, context)
        engine.setScheme(EngineScheme.QUANPIN)
        val cloud = destinationOf("google", requireNotNull(Endpoint.userSupplied(server.url)))
        NetworkConsent(context).accept(NetFeature.CLOUD.name, listOf(cloud))
    }

    @After
    fun close() {
        online.destroyed()
        server.close()
        engine.close()
    }

    private fun typeAndWait() {
        "nihao".forEach { engine.inputLetter(it) }
        online.viewUpdated()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
    }

    private fun awaitRedraw() {
        val deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos()
        while (redraws == 0 && System.nanoTime() < deadline) {
            Thread.sleep(10)
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun aCloudWordReachesTheEngineCandidatesAfterTheDebounce() {
        settings.setBool("general.cloud_candidates", true)
        typeAndWait()
        awaitRedraw()
        assertEquals("测试云词", engine.candidates()[1].text)
        assertEquals(1, redraws)
        assertEquals(1, server.requests.size)
    }

    @Test
    fun aConfiguredProviderPutsItsWordIntoTheCandidates() {
        settings.setString("ai_assistant.provider", "custom")
        settings.setString("ai_assistant.endpoint_custom", "${server.url}/v1/chat/completions")
        settings.setString("ai_assistant.model_custom", "m")
        settings.setBool("ai_assistant.enabled", true)
        NetworkNotices(context).accept(NetworkNotices(context).offer(NetFeature.AI))
        "nihao".forEach { engine.inputLetter(it) }
        online.viewUpdated()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        awaitRedraw()
        assertTrue(engine.candidates().any { it.text == "联想词" })
    }

    @Test
    fun whatWasTypedInTraditionalCharactersReachesTheProviderSimplified() {
        settings.setString("ai_assistant.provider", "custom")
        settings.setString("ai_assistant.endpoint_custom", "${server.url}/v1/chat/completions")
        settings.setString("ai_assistant.model_custom", "m")
        settings.setBool("ai_assistant.enabled", true)
        AssetInstaller.installIfNeeded(context)
        engine.loadConversionTables(AssetInstaller.conversionDir(context).absolutePath)
        NetworkNotices(context).accept(NetworkNotices(context).offer(NetFeature.AI))

        online.wrote("詞庫與漢語")
        "nihao".forEach { engine.inputLetter(it) }
        online.viewUpdated()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))

        assertTrue(server.awaitRequests(1))
        val sent = String(server.requests.single().body, Charsets.UTF_8)
        assertTrue(sent, "词库与汉语" in sent)
    }

    @Test
    fun theProviderPageIsReachableFromTheSettingsScreenAndTheToolbar() {
        val entry = ExternalEntries.load(context).single { it.component.className.endsWith("AiAccountActivity") }
        assertEquals(SettingPage.ONLINE, entry.item.page)
        val toolbar = Intent("app.msime.android.action.AI_ACCOUNT").setPackage(context.packageName)
        assertEquals(entry.component.className, context.packageManager.resolveActivity(toolbar, 0)!!.activityInfo.name)
    }

    @Test
    fun nothingIsRequestedWhileTheSwitchesAreOff() {
        typeAndWait()
        Thread.sleep(200)
        assertEquals(0, server.requests.size)
    }

    @Test
    fun putAwayBeforeTheWaitIsOverTheKeyboardSendsNothing() {
        settings.setBool("general.cloud_candidates", true)
        "nihao".forEach { engine.inputLetter(it) }
        online.viewUpdated()
        online.inputViewFinished()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))
        Thread.sleep(200)
        assertEquals(0, server.requests.size)
    }

    @Test
    fun nothingIsPutInTheListWhileTheUserBrowsesIt() {
        settings.setBool("general.cloud_candidates", true)
        context.setTheme(R.style.Theme_Msime)
        val root = LayoutInflater.from(context).inflate(R.layout.ime_input, null)
        online.attached(root)
        root.findViewById<View>(R.id.expanded_container).visibility = View.VISIBLE
        typeAndWait()
        assertTrue(server.awaitRequests(1))
        Thread.sleep(200)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(engine.candidates().none { it.text == "测试云词" })
    }
}
