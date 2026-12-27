package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.credentials.CredentialVault
import app.msime.android.net.FakeServer
import app.msime.android.net.NetClient
import app.msime.android.net.NetFeature
import app.msime.android.net.NetworkGate
import app.msime.android.privacy.PrivacyGate
import app.msime.android.services.NetworkNotices
import app.msime.android.services.ai.AiContext
import app.msime.android.services.ai.AiFixture
import app.msime.android.services.ai.PoolEntry
import app.msime.android.services.cloud.CloudCandidates
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private class Timers : Timer {
    class Pending(val at: Long, val action: () -> Unit)

    private var now = 0L
    private val pending = mutableListOf<Pending>()

    override fun after(millis: Long, action: () -> Unit): () -> Unit {
        val entry = Pending(now + millis, action)
        pending.add(entry)
        return { pending.remove(entry) }
    }

    fun advance(millis: Long) {
        now += millis
        while (true) {
            val due = pending.filter { it.at <= now }.minByOrNull { it.at } ?: return
            pending.remove(due)
            due.action()
        }
    }
}

private class Submitted(val version: Long, val source: String, val text: String, val note: String, val placement: Int)

private class Sink : SuggestionSink {
    val submitted = mutableListOf<Submitted>()
    val promoted = mutableListOf<Pair<String, List<String>>>()
    var busy = false
    var entries = emptyList<PoolEntry>()

    override fun busy() = busy
    override fun candidates() = entries
    override fun submit(version: Long, source: String, text: String, annotation: String, placement: Int) {
        submitted.add(Submitted(version, source, text, annotation, placement))
    }

    override fun promote(version: Long, chosen: String, pool: List<String>) {
        promoted.add(chosen to pool)
    }

    fun texts() = submitted.map { "${it.source}:${it.text}" }
}

@RunWith(RobolectricTestRunner::class)
class ExternalSuggestionsTest {
    private var cloudBody = """["SUCCESS",[["x",["测试云词"]]]]"""
    private var cloudStatus = 200
    private var jevChoice = "c3"
    private val hold = CountDownLatch(1)
    private var holdCloud = false

    private val server = FakeServer { exchange ->
        val target = exchange.request.target
        when {
            target.startsWith("/request") -> {
                if (holdCloud) hold.await(5, TimeUnit.SECONDS)
                exchange.respond(cloudStatus, cloudBody)
            }

            target.startsWith("/jev") -> exchange.respond(
                200,
                """{"answers":{"candidate":{"type":"choice","choice":"$jevChoice"}}}"""
            )

            else -> {
                val content = JSONObject().put("candidates", JSONArray().put(JSONObject().put("text", "测试智词")))
                val message = JSONObject().put("message", JSONObject().put("content", content.toString()))
                exchange.respond(200, JSONObject().put("choices", JSONArray().put(message)).toString())
            }
        }
    }

    private val f = AiFixture()
    private val timers = Timers()
    private val sink = Sink()
    private val privacy = PrivacyGate()
    private val delivered = LinkedBlockingQueue<Runnable>()
    private val context = AiContext { it }
    private val gate =
        NetworkGate({ _, _ -> true }, { NetworkNotices.switchedOn(f.settings, it) }, { privacy.sensitive })
    private val client = NetClient(
        f.settings,
        gate,
        Executor { delivered.add(it) },
        log = {},
        credentials = CredentialVault(f.credentials)
    )
    private val suggestions by lazy {
        ExternalSuggestions(
            settings = f.settings,
            providers = f.providers,
            client = client,
            context = context,
            privacy = privacy,
            timer = timers,
            sink = sink,
            cloud = CloudCandidates("${server.url}/request")
        )
    }

    @After
    fun close() {
        hold.countDown()
        suggestions.close()
        server.close()
    }

    private fun cloudOn() = f.settings.setBool("general.cloud_candidates", true)

    private fun aiOn(id: String = "custom") {
        f.settings.setBool("ai_assistant.enabled", true)
        f.providers.select(id)
        if (id == "custom") {
            f.providers.setEndpoint("custom", "${server.url}/ai")
            f.providers.setModel("custom", "m")
        }
        if (id == "jev") f.providers.setEndpoint("jev", "${server.url}/jev")
    }

    private fun deliver() {
        val next = requireNotNull(delivered.poll(5, TimeUnit.SECONDS)) { "no response" }
        next.run()
    }

    private fun quiet() {
        assertNull(delivered.poll(300, TimeUnit.MILLISECONDS))
    }

    private fun nihao(version: Long = 1) = snapshot("nihao", "ni hao", version = version)

    @Test
    fun everythingOffSendsNothing() {
        suggestions.onComposition(nihao())
        timers.advance(5_000)
        quiet()
        assertEquals(0, server.requests.size)
        assertTrue(sink.submitted.isEmpty())
    }

    @Test
    fun theCloudCandidateArrivesAfterHalfASecondOfQuiet() {
        cloudOn()
        suggestions.onComposition(nihao())
        timers.advance(499)
        quiet()
        assertEquals(0, server.requests.size)
        timers.advance(1)
        deliver()
        assertEquals(listOf("cloud:测试云词"), sink.texts())
        val only = sink.submitted.single()
        assertEquals(1L, only.version)
        assertEquals("☁️", only.note)
        assertEquals(MsimeEngine.PLACEMENT_SECOND, only.placement)
        assertTrue(server.requests.single().target.contains("text=ni%27hao"))
    }

    @Test
    fun everyChangeRestartsTheDebounce() {
        cloudOn()
        for (i in 1..5) {
            suggestions.onComposition(snapshot("nihao".take(i), "ni", version = i.toLong()))
            timers.advance(400)
        }
        assertEquals(0, server.requests.size)
        timers.advance(100)
        deliver()
        assertEquals(1, server.requests.size)
    }

    @Test
    fun theSameCompositionSeenAgainDoesNotRestartAnything() {
        cloudOn()
        suggestions.onComposition(nihao())
        timers.advance(300)
        suggestions.onComposition(nihao())
        timers.advance(200)
        deliver()
        assertEquals(1, server.requests.size)
        suggestions.onComposition(nihao())
        timers.advance(1_000)
        quiet()
        assertEquals(1, server.requests.size)
    }

    @Test
    fun clearingTheCompositionDropsTheRequestInFlight() {
        cloudOn()
        holdCloud = true
        suggestions.onComposition(nihao(1))
        timers.advance(500)
        assertTrue(server.awaitRequests(1))
        suggestions.onComposition(null)
        hold.countDown()
        deliver()
        assertTrue(sink.submitted.isEmpty())
    }

    @Test
    fun aRememberedCloudWordIsShownAtOnceWhileTheRequestStillGoes() {
        cloudOn()
        suggestions.onComposition(nihao(1))
        timers.advance(500)
        deliver()
        suggestions.onComposition(null)
        suggestions.onComposition(nihao(3))
        assertEquals(listOf("cloud:测试云词", "cloud:测试云词"), sink.texts())
        assertEquals(3L, sink.submitted.last().version)
        timers.advance(500)
        deliver()
        assertEquals(2, server.requests.size)
    }

    @Test
    fun failuresProduceNothingAndAreNotRetried() {
        cloudOn()
        for ((version, answer) in listOf(500 to "", 200 to "<html>", 200 to "[]").withIndex()) {
            cloudStatus = answer.first
            cloudBody = answer.second
            suggestions.onComposition(snapshot("ni".repeat(version + 1), "ni", version = version + 1L))
            timers.advance(500)
            deliver()
        }
        assertTrue(sink.submitted.isEmpty())
        assertEquals(3, server.requests.size)
    }

    @Test
    fun aSensitiveFieldSendsNothingEvenWithEverythingOn() {
        cloudOn()
        aiOn()
        privacy.onEditor(0x81, 0)
        suggestions.onComposition(nihao())
        timers.advance(1_000)
        quiet()
        assertEquals(0, server.requests.size)
    }

    @Test
    fun aiAsksOnceAfterTypingStopsAndCloudComesFirstInTime() {
        cloudOn()
        aiOn()
        suggestions.onComposition(nihao())
        timers.advance(500)
        deliver()
        timers.advance(150)
        deliver()
        assertEquals(listOf("cloud:测试云词", "ai:测试智词"), sink.texts())
        val ai = sink.submitted.last()
        assertEquals("🤖", ai.note)
        assertEquals(MsimeEngine.PLACEMENT_PAGE_END, ai.placement)
        assertEquals(1, server.requests.count { it.target == "/ai" })
    }

    @Test
    fun theAiPositionAndBadgeFollowTheSettings() {
        aiOn()
        f.settings.setString("ai_assistant.candidate_position", "second")
        f.settings.setString("appearance.candidate_ai_badge_style", "whale")
        suggestions.onComposition(nihao())
        timers.advance(650)
        deliver()
        assertEquals(MsimeEngine.PLACEMENT_SECOND, sink.submitted.single().placement)
        assertEquals("🐳", sink.submitted.single().note)
    }

    @Test
    fun aCachedAnswerComesBackImmediatelyWithoutANewRequest() {
        aiOn()
        suggestions.onComposition(nihao(1))
        timers.advance(650)
        deliver()
        suggestions.onComposition(null)
        suggestions.onComposition(nihao(3))
        assertEquals(listOf("ai:测试智词", "ai:测试智词"), sink.texts())
        timers.advance(1_000)
        quiet()
        assertEquals(1, server.requests.size)
    }

    @Test
    fun aNewContextOrPromptSlotAsksAgain() {
        aiOn()
        suggestions.onComposition(nihao(1))
        timers.advance(650)
        deliver()
        suggestions.onComposition(null)
        suggestions.onSelected("别的词", stillComposing = false)
        suggestions.onComposition(nihao(3))
        timers.advance(650)
        deliver()
        suggestions.onComposition(null)
        f.settings.setString("ai_assistant.prompt_custom_2", "二")
        f.settings.setString("ai_assistant.prompt_id", "custom_2")
        suggestions.onComposition(nihao(5))
        timers.advance(650)
        deliver()
        assertEquals(3, server.requests.size)
        assertTrue(String(server.requests[1].body).contains("别的词"))
    }

    @Test
    fun wordsCommittedInASensitiveFieldNeverEnterTheContext() {
        privacy.onEditor(0x81, 0)
        suggestions.onSelected("你好", stillComposing = false)
        privacy.onEditorFinished()
        assertEquals("", context.text())
        suggestions.onSelected("世界", stillComposing = false)
        assertEquals("世界", context.text())
        suggestions.onEditorChanged()
        assertEquals("", context.text())
    }

    @Test
    fun aPartlySelectedCompositionSendsNothingUntilItIsFinished() {
        cloudOn()
        aiOn()
        suggestions.onComposition(nihao(1))
        suggestions.onSelected("你", stillComposing = true)
        suggestions.onComposition(snapshot("hao", "hao", version = 2))
        timers.advance(1_000)
        quiet()
        assertEquals(0, server.requests.size)
        suggestions.onSelected("好", stillComposing = false)
        suggestions.onComposition(null)
        suggestions.onComposition(snapshot("hao", "hao", version = 3))
        timers.advance(650)
        deliver()
        deliver()
        assertEquals(2, server.requests.size)
    }

    @Test
    fun nothingIsSubmittedWhileTheUserIsBrowsingCandidates() {
        cloudOn()
        sink.busy = true
        suggestions.onComposition(nihao())
        timers.advance(500)
        deliver()
        assertTrue(sink.submitted.isEmpty())
    }

    @Test
    fun jevSendsThePoolAfterTwoHundredMillisecondsAndPromotesTheChoice() {
        aiOn("jev")
        sink.entries = listOf("甲乙", "丙丁", "戊己", "庚辛").map { PoolEntry(it, "quanpin") }
        suggestions.onComposition(snapshot("jiayi", "jia yi"))
        timers.advance(199)
        assertEquals(0, server.requests.size)
        timers.advance(1)
        deliver()
        assertEquals(listOf("庚辛" to listOf("甲乙", "丙丁", "戊己", "庚辛")), sink.promoted)
        assertTrue(sink.submitted.isEmpty())
    }

    @Test
    fun aRememberedSelectorChoiceIsAppliedAtOnce() {
        aiOn("jev")
        sink.entries = listOf("甲乙", "丙丁", "戊己", "庚辛").map { PoolEntry(it, "quanpin") }
        suggestions.onComposition(snapshot("jiayi", "jia yi", version = 1))
        timers.advance(200)
        deliver()
        suggestions.onComposition(null)
        suggestions.onComposition(snapshot("jiayi", "jia yi", version = 3))
        assertEquals(2, sink.promoted.size)
        timers.advance(1_000)
        quiet()
        assertEquals(1, server.requests.size)
    }

    @Test
    fun jevDoesNotAskWithFewerThanTwoPoolWords() {
        aiOn("jev")
        sink.entries = listOf(PoolEntry("甲乙", "quanpin"))
        suggestions.onComposition(snapshot("jiayi", "jia yi"))
        timers.advance(500)
        quiet()
        assertEquals(0, server.requests.size)
    }

    @Test
    fun switchingTheFieldCancelsWhatIsInFlight() {
        cloudOn()
        holdCloud = true
        suggestions.onComposition(nihao())
        timers.advance(500)
        assertTrue(server.awaitRequests(1))
        suggestions.onEditorChanged()
        hold.countDown()
        deliver()
        assertTrue(sink.submitted.isEmpty())
    }

    @Test
    fun aTokenEnteredLaterIsUsedFromTheNextField() {
        aiOn("deepseek")
        f.providers.setEndpoint("deepseek", "${server.url}/ai")
        suggestions.onComposition(nihao(1))
        timers.advance(1_000)
        quiet()
        f.providers.setToken("deepseek", "sk-late")
        suggestions.onEditorChanged()
        suggestions.onComposition(nihao(3))
        timers.advance(650)
        deliver()
        assertEquals("Bearer sk-late", server.requests.single().headers["authorization"])
    }

    @Test
    fun theSwitchesGateTheirOwnFeatureOnly() {
        assertEquals(false, NetworkNotices.switchedOn(f.settings, NetFeature.CLOUD))
        assertEquals(false, NetworkNotices.switchedOn(f.settings, NetFeature.AI))
        cloudOn()
        assertEquals(true, NetworkNotices.switchedOn(f.settings, NetFeature.CLOUD))
        assertEquals(false, NetworkNotices.switchedOn(f.settings, NetFeature.AI))
    }
}
