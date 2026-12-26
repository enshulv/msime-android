package app.msime.android.services.ai

import app.msime.android.credentials.CredentialStatus
import app.msime.android.net.Endpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AiProvidersTest {
    private val f = AiFixture()
    private val providers = f.providers

    private fun row(id: String) = BUILT_IN_PROVIDERS.single { it.id == id }.let { listOf(it.endpoint, it.model) }

    @Test
    fun theBuiltInTableMatchesTheSpecification() {
        assertEquals(
            listOf(
                "deepseek", "openai", "siliconflow", "groq", "minimax", "moonshot", "zhipu", "dashscope",
                "volcengine", "openrouter", "ollama", "custom", "jev"
            ),
            BUILT_IN_PROVIDERS.map { it.id }
        )
        assertEquals(listOf("https://api.deepseek.com/chat/completions", "deepseek-v4-flash"), row("deepseek"))
        assertEquals(listOf("https://api.openai.com/v1/chat/completions", "gpt-4o-mini"), row("openai"))
        assertEquals(listOf("https://api.siliconflow.cn/v1/chat/completions", "Qwen/Qwen3-8B"), row("siliconflow"))
        assertEquals(listOf("https://api.groq.com/openai/v1/chat/completions", "qwen/qwen3.8-27b"), row("groq"))
        assertEquals(listOf("https://api.minimax.cn/v1/chat/completions", "MiniMax-M3.1-Flash-Preview"), row("minimax"))
        assertEquals(listOf("https://api.moonshot.cn/v1/chat/completions", "kimi-k2-0905-preview"), row("moonshot"))
        assertEquals(listOf("https://open.bigmodel.cn/api/paas/v4/chat/completions", "glm-4-flash"), row("zhipu"))
        assertEquals(
            listOf("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions", "qwen-plus"),
            row("dashscope")
        )
        assertEquals(
            listOf("https://ark.cn-beijing.volces.com/api/v3/chat/completions", "doubao-seed-1.6-flash"),
            row("volcengine")
        )
        assertEquals(listOf("https://openrouter.ai/api/v1/chat/completions", "openrouter/auto"), row("openrouter"))
        assertEquals(listOf("http://localhost:11434/v1/chat/completions", ""), row("ollama"))
        assertEquals(listOf("", ""), row("custom"))
        assertEquals(listOf("https://api.typesafe.ai/v1/systemone", "jev-1.13.0"), row("jev"))
    }

    @Test
    fun emptySettingsFallBackToDefaultsAndOnlyChangedValuesAreStored() {
        assertEquals("deepseek", providers.selected())
        assertEquals("deepseek-v4-flash", providers.model("deepseek"))
        providers.setModel("deepseek", "  my-model ")
        providers.setEndpoint("deepseek", "api.example.com/v1/chat/completions")
        assertEquals("my-model", providers.model("deepseek"))
        assertEquals("api.example.com/v1/chat/completions", providers.endpoint("deepseek"))
        providers.setModel("deepseek", "")
        providers.setEndpoint("deepseek", "https://api.deepseek.com/chat/completions")
        assertEquals("deepseek-v4-flash", providers.model("deepseek"))
        assertEquals("", f.settings.getString("ai_assistant.endpoint_deepseek", ""))
    }

    @Test
    fun anEndpointThatIsNotAWebAddressIsRefused() {
        assertFalse(providers.setEndpoint("custom", "ftp://x/y"))
        assertTrue(providers.setEndpoint("custom", "http://192.168.1.2:1234/v1/chat/completions"))
        assertEquals("http://192.168.1.2:1234/v1/chat/completions", providers.endpoint("custom"))
    }

    @Test
    fun aMissingSchemeGetsHttps() {
        providers.setEndpoint("custom", "api.example.com/v1/chat/completions")
        providers.setModel("custom", "m")
        providers.select("custom")
        assertEquals("https://api.example.com/v1/chat/completions", providers.current()!!.endpoint.address)
    }

    @Test
    fun aProviderThatNeedsATokenIsNotReadyWithoutOne() {
        providers.select("deepseek")
        assertNull(providers.current())
        providers.setToken("deepseek", "sk-1")
        assertEquals("Bearer sk-1", f.authorization(providers.current()!!))
        providers.select("openai")
        assertNull(providers.current())
        providers.select("deepseek")
        assertEquals("Bearer sk-1", f.authorization(providers.current()!!))
    }

    @Test
    fun ollamaSendsNoTokenAndNeedsAModel() {
        providers.select("ollama")
        assertNull(providers.current())
        providers.setModel("ollama", "llama3")
        providers.setToken("ollama", "ignored-token")
        assertFalse(providers.current()!!.authorized)
    }

    @Test
    fun theCustomProviderMayGoWithoutAToken() {
        providers.select("custom")
        providers.setEndpoint("custom", "http://10.0.0.2/v1/chat/completions")
        providers.setModel("custom", "m")
        assertFalse(providers.current()!!.authorized)
        providers.setToken("custom", "t-1")
        assertEquals("Bearer t-1", f.authorization(providers.current()!!))
    }

    @Test
    fun jevNeedsATokenOnlyForTheOfficialAddress() {
        providers.select("jev")
        assertNull(providers.current())
        providers.setEndpoint("jev", "http://192.168.0.9/v1/systemone")
        assertNotNull(providers.current())
        providers.setEndpoint("jev", "")
        providers.setToken("jev", "k")
        assertNotNull(providers.current())
    }

    @Test
    fun theGenerativeProviderIsRememberedAndJevNeverEntersIt() {
        providers.select("openai")
        providers.select("jev")
        assertEquals("jev", providers.selected())
        assertEquals("openai", providers.generationId())
        assertEquals("openai", f.settings.getString("ai_assistant.generate_provider", null))
        providers.select("zhipu")
        assertEquals("zhipu", providers.generationId())
    }

    @Test
    fun aGenerativeKeyHoldingJevReadsAsTheDefault() {
        f.settings.setString("ai_assistant.generate_provider", "jev")
        assertEquals("deepseek", providers.generationId())
    }

    @Test
    fun aSelectionThatNoLongerExistsFallsBackToTheDefault() {
        f.settings.setString("ai_assistant.provider", "gone")
        assertEquals("deepseek", providers.selected())
    }

    @Test
    fun userProvidersCanBeAddedRenamedAndRemovedEachWithItsOwnToken() {
        val first = providers.addCustom("家里的")
        val second = providers.addCustom("公司的")
        assertEquals(listOf("家里的", "公司的"), providers.custom().map { it.name })
        providers.select(first)
        providers.setEndpoint(first, "http://10.0.0.2/v1/chat/completions")
        providers.setModel(first, "m1")
        providers.setEndpoint(second, "http://10.0.0.3/v1/chat/completions")
        providers.setToken(first, "t-first")
        providers.setToken(second, "t-second")
        assertEquals("Bearer t-first", f.authorization(providers.current()!!))
        providers.renameCustom(second, "新名")
        assertEquals("新名", providers.custom()[1].name)
        providers.removeCustom(first)
        assertEquals(listOf(second), providers.custom().map { it.id })
        assertEquals("deepseek", providers.selected())
        assertEquals(CredentialStatus.Empty, providers.tokenStatus(first))
        assertTrue(providers.tokenStatus(second) is CredentialStatus.Filled)
    }

    @Test
    fun anIdOfARemovedProviderIsNotReused() {
        val first = providers.addCustom("a")
        providers.removeCustom(first)
        assertTrue(providers.addCustom("b") != first)
    }

    @Test
    fun tokensAreNeverStoredInTheSettings() {
        f.ready()
        assertNull(f.settings.getString("ai_assistant.token_deepseek", null))
        assertFalse(f.settings.raw().all.values.any { it.toString().contains("sk-token-1") })
    }

    @Test
    fun aKeyCannotBeStoredBeforeItsAddressIsKnown() {
        assertFalse(providers.setToken("custom", "t-1"))
        assertEquals(CredentialStatus.Empty, providers.tokenStatus("custom"))
    }

    @Test
    fun translationBorrowsTheGenerativeProviderWithoutTheAiSwitch() {
        assertNull(providers.translationTarget())
        f.ready("openai", "sk-o")
        providers.select("jev")
        val target = providers.translationTarget()!!
        assertEquals("openai", target.provider)
        assertEquals("https://api.openai.com/v1/chat/completions", target.address)
        assertEquals(listOf("Content-Type" to "application/json; charset=utf-8"), target.headers)
        assertEquals(
            "Bearer sk-o",
            f.authorization(target.secrets, Endpoint.userSupplied(target.address)!!)
        )
        assertEquals(
            mapOf(
                "model" to "gpt-4o-mini",
                "stream" to false,
                "temperature" to 0,
                "response_format" to mapOf("type" to "json_object")
            ),
            target.body
        )
    }

    @Test
    fun translationFieldsFollowTheHostAndTheModel() {
        f.ready()
        assertEquals(mapOf("type" to "disabled"), providers.translationTarget()!!.body["thinking"])
        f.ready("openai")
        providers.setModel("openai", "gpt-5-mini")
        val body = providers.translationTarget()!!.body
        assertEquals("low", body["reasoning_effort"])
        assertFalse("temperature" in body)
    }
}
