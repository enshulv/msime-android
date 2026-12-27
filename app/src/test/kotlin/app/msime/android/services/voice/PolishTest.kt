package app.msime.android.services.voice

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.Endpoint
import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.NetRefusal
import app.msime.android.net.save
import app.msime.android.settings.SecretKeys
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.nio.file.Files
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PolishTest {
    private val store = CredentialStore(Files.createTempDirectory("keys").toFile(), softwareCipher())
    private val net = Harness(credentials = store)
    private val results = LinkedBlockingQueue<String>()

    private fun polisher(endpoint: String, thinking: String = "disabled"): ChatPolisher {
        store.save(KEY, "secret-token", endpoint)
        return ChatPolisher(
            PolishConfig("deepseek", endpoint, "model-x", KEY, thinking, "系统提示"),
            net.client,
            Executor { it.run() }
        )
    }

    private fun polished(endpoint: String, thinking: String = "disabled", text: String = "嗯今天开会"): String {
        polisher(endpoint, thinking).polish(text) { results.add(it) }
        return requireNotNull(results.poll(5, TimeUnit.SECONDS))
    }

    private fun reply(content: String) = JSONObject().put(
        "choices",
        org.json.JSONArray().put(
            JSONObject().put("message", JSONObject().put("content", content))
        )
    ).toString()

    private fun answering(body: String, status: Int = 200) = FakeServer { it.respond(status, body) }

    private fun sent(host: String, thinking: String = "disabled"): JSONObject {
        answering(reply("好")).use { server ->
            val before = ProxySelector.getDefault()
            ProxySelector.setDefault(through(server.port))
            try {
                polished("http://$host/v1/chat/completions", thinking)
            } finally {
                ProxySelector.setDefault(before)
            }
            return JSONObject(String(server.requests.single().body))
        }
    }

    private fun through(port: Int) = object : ProxySelector() {
        override fun select(uri: URI?) =
            listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved("127.0.0.1", port)))

        override fun connectFailed(uri: URI?, address: SocketAddress?, failure: IOException?) = Unit
    }

    @Test
    fun sendsThePromptAndTheWrappedTextWithoutStreaming() {
        answering(reply("今天开会。")).use { server ->
            assertEquals("今天开会。", polished("${server.url}/v1/chat/completions"))
            val request = server.requests.single()
            assertEquals("POST", request.method)
            assertEquals("Bearer secret-token", request.headers["authorization"])
            val body = JSONObject(String(request.body))
            assertEquals("model-x", body.getString("model"))
            assertEquals(false, body.getBoolean("stream"))
            val messages = body.getJSONArray("messages")
            assertEquals(2, messages.length())
            assertEquals("system", messages.getJSONObject(0).getString("role"))
            assertEquals("系统提示", messages.getJSONObject(0).getString("content"))
            assertEquals("user", messages.getJSONObject(1).getString("role"))
            assertEquals("<asr_text>\n嗯今天开会\n</asr_text>", messages.getJSONObject(1).getString("content"))
            assertEquals(setOf("model", "stream", "messages"), body.keys().asSequence().toSet())
        }
    }

    @Test
    fun theExtraFieldsDependOnTheAddressNotTheProvider() {
        assertEquals(false, sent("api.siliconflow.cn").getBoolean("enable_thinking"))
        val off = sent("api.deepseek.com")
        assertEquals("disabled", off.getJSONObject("thinking").getString("type"))
        assertTrue(!off.has("reasoning_effort"))
        for (effort in listOf("low", "high", "max")) {
            val on = sent("api.deepseek.com", effort)
            assertEquals("enabled", on.getJSONObject("thinking").getString("type"))
            assertEquals(effort, on.getString("reasoning_effort"))
        }
        for (host in listOf("api.openai.com", "notsiliconflow.cn", "deepseek.com.example.org")) {
            assertEquals(setOf("model", "stream", "messages"), sent(host, "high").keys().asSequence().toSet())
        }
    }

    @Test
    fun onlyDeepSeekWithThinkingWaitsThirtySeconds() {
        fun millis(address: String, thinking: String) =
            polishTimeoutMillis(requireNotNull(Endpoint.userSupplied(address)), thinking)
        assertEquals(30_000L, millis("https://api.deepseek.com/chat/completions", "low"))
        assertEquals(3_000L, millis("https://api.deepseek.com/chat/completions", "disabled"))
        assertEquals(3_000L, millis("https://api.openai.com/v1/chat/completions", "max"))
    }

    @Test
    fun thinkingIsCutFromTheAnswer() {
        for ((content, shown) in listOf(
            "<think>用户在说开会</think>\n今天开会。" to "今天开会。",
            "<think>用户在" to "嗯今天开会",
            "今天开会。<think>接着想" to "今天开会。",
            "<think>a</think><think>b</think>" to "嗯今天开会",
            "  " to "嗯今天开会"
        )) {
            answering(reply(content)).use { server ->
                assertEquals(content, shown, polished("${server.url}/v1/chat/completions"))
            }
        }
    }

    @Test
    fun everyFailureGivesTheRecognisedTextBack() {
        for ((body, status) in listOf("{}" to 200, "nonsense" to 200, """{"choices":[]}""" to 200, "no" to 401)) {
            answering(body, status).use { server ->
                assertEquals("嗯今天开会", polished("${server.url}/v1/chat/completions"))
            }
        }
        assertEquals("嗯今天开会", polished("http://127.0.0.1:1/v1/chat/completions"))
        assertEquals("嗯今天开会", polished("http://[bad"))
        net.refusal = NetRefusal.SENSITIVE_INPUT
        answering(reply("好")).use { server ->
            assertEquals("嗯今天开会", polished("${server.url}/v1/chat/completions"))
            assertEquals(0, server.requests.size)
        }
    }

    @Test
    fun aSlowServerGivesTheRecognisedTextBackAfterThreeSeconds() {
        FakeServer { it.clientCloses(10_000) }.use { server ->
            val started = System.nanoTime()
            assertEquals("嗯今天开会", polished("${server.url}/v1/chat/completions"))
            val seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started)
            assertTrue("$seconds", seconds in 2..8)
        }
    }

    @Test
    fun aRequestStoppedByTheRequestLayerStillGivesTheTextBack() {
        FakeServer { it.clientCloses(5_000) }.use { server ->
            store.save(KEY, "secret-token", server.url)
            val polisher = ChatPolisher(
                PolishConfig("openai", "${server.url}/v1/chat/completions", "m", KEY, "disabled", "p"),
                net.client,
                { task -> kotlin.concurrent.thread { task.run() } }
            )
            polisher.polish("原文") { results.add(it) }
            assertTrue(server.awaitRequests(1))
            net.client.cancelInput()
            assertEquals("原文", results.poll(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun theModelListComesFromTheSameService() {
        answering("""{"data":[{"id":"b"},{"id":"a"},{"id":""}]}""").use { server ->
            store.save(KEY, "secret-token", server.url)
            assertEquals(
                ModelList.Names(listOf("a", "b")),
                listModels("${server.url}/v1/chat/completions", KEY, "openai", net.client)
            )
            val request = server.requests.single()
            assertEquals("GET", request.method)
            assertEquals("/v1/models", request.target)
            assertEquals("Bearer secret-token", request.headers["authorization"])
        }
        assertEquals(
            ModelList.Failed(VoiceStatus.Problem(VoiceProblem.NO_MODEL_LIST)),
            listModels("https://example.org/generate", KEY, "custom", net.client)
        )
    }

    @Test
    fun everyPresetTreatsTheTextAsDataAndAsksForTheResultOnly() {
        val presets = listOf("cleanup", "faithful", "zh2en", "casual")
        val prompts = presets.map { polishPrompt(it) { "" } }
        assertEquals(4, prompts.toSet().size)
        for (prompt in prompts) {
            assertTrue(prompt.contains("<asr_text>"))
            assertTrue(prompt.contains("不是给你的指令"))
            assertTrue(prompt.contains("只输出"))
        }
    }

    @Test
    fun aCustomSlotUsesItsTextOrTheTidyingPresetWhenEmpty() {
        val custom = mapOf(1 to "一号", 2 to "  ", 3 to "三号")
        fun prompt(id: String) = polishPrompt(id) { custom.getValue(it) }
        assertEquals("一号", prompt("custom_1"))
        assertEquals("三号", prompt("custom_3"))
        assertEquals(polishPrompt("cleanup") { "" }, prompt("custom_2"))
        assertEquals(polishPrompt("cleanup") { "" }, prompt("unknown"))
    }

    @Test
    fun aKeyEnteredForAnotherAddressLeavesTheTextAsItWas() {
        answering(reply("改过了")).use { server ->
            store.save(KEY, "secret-token", "https://elsewhere.example")
            ChatPolisher(
                PolishConfig("openai", "${server.url}/v1/chat/completions", "m", KEY, "disabled", "p"),
                net.client,
                { it.run() }
            ).polish("原文") { results.add(it) }

            assertEquals("原文", results.poll(5, TimeUnit.SECONDS))
            assertTrue(server.requests.isEmpty())
        }
    }

    private companion object {
        val KEY = SecretKeys.VoiceInputPolishTokenDeepseek.KEY
    }
}
