package app.msime.android.services.ai

import app.msime.android.net.NetBody
import app.msime.android.net.NetFeature
import app.msime.android.net.NetTimeouts
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChatProtocolTest {
    private val f = AiFixture()

    private fun request(syllables: List<String> = listOf("ni", "hao"), context: String = "前文") =
        ChatProtocol.request(f.providers.current()!!, AiOptions.from(f.settings), syllables, context)

    private fun body() = JSONObject(String((request().body as NetBody.Bytes).bytes, Charsets.UTF_8))

    private fun authorization() = request().let { f.authorization(it.secrets, it.endpoint) }

    @Test
    fun theRequestCarriesModelPromptAndUserObject() {
        f.ready()
        f.settings.setInt("ai_assistant.candidate_limit", 5)
        val request = request()
        assertEquals("POST", request.method)
        assertEquals(NetFeature.AI, request.feature)
        assertEquals("application/json; charset=utf-8", request.body!!.contentType)
        val body = body()
        assertEquals("deepseek-v4-flash", body.getString("model"))
        assertFalse(body.getBoolean("stream"))
        val messages = body.getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals(DEFAULT_PROMPT, messages.getJSONObject(0).getString("content"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        val user = JSONObject(messages.getJSONObject(1).getString("content"))
        assertEquals(setOf("segmented_pinyin", "context", "candidate_limit"), user.keys().asSequence().toSet())
        assertEquals(JSONArray(listOf("ni", "hao")).toString(), user.getJSONArray("segmented_pinyin").toString())
        assertEquals("前文", user.getString("context"))
        assertEquals(5, user.getInt("candidate_limit"))
    }

    @Test
    fun theCandidateLimitOutOfRangeIsThree() {
        for (value in listOf(0, 11, -4)) {
            f.settings.setInt("ai_assistant.candidate_limit", value)
            assertEquals(3, AiOptions.from(f.settings).limit)
        }
        for (value in listOf(1, 10)) {
            f.settings.setInt("ai_assistant.candidate_limit", value)
            assertEquals(value, AiOptions.from(f.settings).limit)
        }
    }

    @Test
    fun theSelectedPromptSlotIsSentAndEmptyOrUnknownSlotsUseSensibleOnes() {
        f.settings.setString("ai_assistant.prompt_custom_1", "一号")
        f.settings.setString("ai_assistant.prompt_custom_2", "二号")
        assertEquals("一号", AiOptions.from(f.settings).prompt)
        f.settings.setString("ai_assistant.prompt_id", "custom_2")
        assertEquals("二号", AiOptions.from(f.settings).prompt)
        f.settings.setString("ai_assistant.prompt_id", "custom_3")
        assertEquals(DEFAULT_PROMPT, AiOptions.from(f.settings).prompt)
        f.settings.setString("ai_assistant.prompt_id", "custom_9")
        assertEquals("一号", AiOptions.from(f.settings).prompt)
    }

    @Test
    fun theDefaultPromptAsksForThePromisedJsonShape() {
        for (needle in listOf("candidates", "text", "JSON", "拼音")) {
            assertTrue(needle, needle in DEFAULT_PROMPT)
        }
    }

    @Test
    fun authorisationIsABearerTokenAndAbsentWithoutOne() {
        f.ready()
        assertEquals("Bearer sk-token-1", authorization())
        f.providers.select("ollama")
        f.providers.setModel("ollama", "llama3")
        assertNull(authorization())
    }

    @Test
    fun jsonModeAutoAddsTheFormatOnlyForOpenAiAndDeepSeek() {
        val table = mapOf(
            "https://api.openai.com/v1/chat/completions" to true,
            "https://api.deepseek.com/chat/completions" to true,
            "https://openai.com/v1" to true,
            "https://api.siliconflow.cn/v1/chat/completions" to false,
            "http://192.168.1.2:1234/v1/chat/completions" to false,
            "https://172.16.example.com/v1" to false,
            "http://localhost:11434/v1" to false,
            "http://[::1]/v1" to false,
            "http://0.0.0.0/v1" to false,
            "http://127.0.0.1/v1" to false,
            "http://10.1.2.3/v1" to false,
            "http://172.31.0.1/v1" to false,
            "https://notopenai.com/v1" to false,
            "https://openai.com.evil.example/v1" to false
        )
        f.ready("custom")
        f.providers.setModel("custom", "m")
        for ((address, expected) in table) {
            f.providers.setEndpoint("custom", address)
            assertEquals(address, expected, body().has("response_format"))
        }
    }

    @Test
    fun jsonModeForceAndOffIgnoreTheHost() {
        f.ready("custom")
        f.providers.setModel("custom", "m")
        f.providers.setEndpoint("custom", "http://127.0.0.1/v1")
        f.settings.setString("ai_assistant.json_mode", "force")
        assertEquals("json_object", body().getJSONObject("response_format").getString("type"))
        f.providers.setEndpoint("custom", "https://api.openai.com/v1")
        f.settings.setString("ai_assistant.json_mode", "off")
        assertFalse(body().has("response_format"))
    }

    @Test
    fun deepSeekThinkingFieldsFollowTheStrength() {
        f.ready()
        assertEquals("disabled", body().getJSONObject("thinking").getString("type"))
        assertFalse(body().has("reasoning_effort"))
        assertEquals(512, body().getInt("max_tokens"))
        assertEquals(0.2, body().getDouble("temperature"), 0.0)
        assertEquals(NetTimeouts.AI, request().timeouts)
        for (strength in listOf("low", "high", "max")) {
            f.settings.setString("ai_assistant.thinking", strength)
            assertEquals("enabled", body().getJSONObject("thinking").getString("type"))
            assertEquals(strength, body().getString("reasoning_effort"))
            assertEquals(8192, body().getInt("max_tokens"))
            assertEquals(0.2, body().getDouble("temperature"), 0.0)
            assertEquals(NetTimeouts.AI_REASONING, request().timeouts)
        }
    }

    @Test
    fun hostRulesGoByHostNameNotBySelectedProvider() {
        f.ready("custom")
        f.providers.setModel("custom", "m")
        f.providers.setEndpoint("custom", "https://api.deepseek.com/chat/completions")
        assertEquals("disabled", body().getJSONObject("thinking").getString("type"))
        f.providers.setEndpoint("custom", "https://sub.siliconflow.cn/v1")
        assertFalse(body().getBoolean("enable_thinking"))
        assertFalse(body().has("thinking"))
        f.providers.setEndpoint("custom", "https://notsiliconflow.cn/v1")
        assertFalse(body().has("enable_thinking"))
        f.ready()
        f.providers.setEndpoint("deepseek", "http://127.0.0.1/v1")
        f.settings.setString("ai_assistant.thinking", "high")
        assertFalse(body().has("thinking"))
        assertEquals(512, body().getInt("max_tokens"))
    }

    @Test
    fun reasoningModelsOfOpenAiGetEffortAndNoTemperature() {
        f.ready("openai")
        for (model in listOf("gpt-5", "GPT-5-mini", "gpt-6.1", "gpt-6", "o1-mini", "o3-pro", "o9-x")) {
            f.providers.setModel("openai", model)
            assertEquals(model, "low", body().getString("reasoning_effort"))
            assertFalse(model, body().has("temperature"))
            assertEquals(model, 8192, body().getInt("max_completion_tokens"))
            assertEquals(model, NetTimeouts.AI_REASONING, request().timeouts)
        }
        for (model in listOf("gpt-4o-mini", "gpt-50", "o10-x", "oo-1", "o1", "o1.5")) {
            f.providers.setModel("openai", model)
            assertFalse(model, body().has("reasoning_effort"))
            assertEquals(model, 512, body().getInt("max_completion_tokens"))
            assertFalse(model, body().has("max_tokens"))
            assertEquals(model, NetTimeouts.AI, request().timeouts)
        }
        f.ready("groq")
        f.providers.setModel("groq", "gpt-5")
        assertFalse(body().has("reasoning_effort"))
        assertEquals(512, body().getInt("max_tokens"))
    }

    private fun answer(content: String) = JSONObject()
        .put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", content))))
        .toString()

    @Test
    fun theFirstCandidateTextOfTheContentIsTaken() {
        assertEquals("测试智词", ChatProtocol.parse(answer("""{"candidates":[{"text":"测试智词"},{"text":"另一个"}]}""")))
        assertEquals("测试智词", ChatProtocol.parse(answer("""<think>想一想</think>{"candidates":[{"text":"测试智词"}]}""")))
        assertEquals(
            "词",
            ChatProtocol.parse(answer("\n\n<think>a</think>\n<think>b</think>\n {\"candidates\":[{\"text\":\"词\"}]}"))
        )
    }

    @Test
    fun malformedContentIsNoResult() {
        for (content in listOf(
            "<think>没说完",
            "```json\n{\"candidates\":[{\"text\":\"词\"}]}\n```",
            """{"candidates":[]}""",
            """{"candidates":["词"]}""",
            """{"candidates":[{"text":""}]}""",
            """{"candidates":[{"text":7}]}""",
            """{"candidates":{"text":"词"}}""",
            """{"candidates":[{"text":"词"}]} 好了""",
            "",
            "不是 JSON"
        )) {
            assertNull(content, ChatProtocol.parse(answer(content)))
        }
    }

    @Test
    fun aResponseWithoutContentIsNoResult() {
        for (body in listOf("""{"error":{"message":"x"}}""", """{"choices":[]}""", """{"choices":[{}]}""", "{}")) {
            assertNull(body, ChatProtocol.parse(body))
        }
    }

    @Test(expected = org.json.JSONException::class)
    fun aResponseThatIsNotJsonIsReportedAsSuch() {
        ChatProtocol.parse("<html>")
    }
}
