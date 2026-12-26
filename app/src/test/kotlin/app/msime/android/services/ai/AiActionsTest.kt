package app.msime.android.services.ai

import app.msime.android.net.NetRequest
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AiActionsTest {
    private val f = AiFixture()

    private fun success(body: String) = NetResult.Success(200, emptyMap(), body.toByteArray())

    @Test
    fun theModelListReplacesTheCompletionPathAndKeepsTheQuery() {
        f.providers.setEndpoint("custom", "https://api.example.com/v1/chat/completions?api-version=2")
        f.ready("custom")
        val request = AiActions.modelsRequest(f.providers.draft("custom")!!)
        assertEquals("GET", request.method)
        assertEquals("https://api.example.com/v1/models?api-version=2", request.endpoint.address)
        assertEquals(NetRequest.MODEL_LIST_LIMIT, request.responseLimit)
        assertEquals(NetTimeouts.TEST, request.timeouts)
        assertTrue(request.connectionTest)
        assertEquals("Bearer sk-token-1", f.authorization(request.secrets, request.endpoint))
    }

    @Test
    fun aModelListNeedsNoModelToBeConfigured() {
        val draft = f.providers.draft("ollama")!!
        assertEquals("http://localhost:11434/v1/models", AiActions.modelsRequest(draft).endpoint.address)
    }

    @Test
    fun theModelNamesAreRead() {
        assertEquals(listOf("a", "b"), AiActions.parseModels("""{"data":[{"id":"a"},{"id":"b"},{"x":1}]}"""))
        assertNull(AiActions.parseModels("""{"error":1}"""))
        assertNull(AiActions.parseModels("""{"data":[]}"""))
    }

    @Test
    fun theConnectionTestSendsTheSameShapeWithTheTestLimits() {
        f.ready()
        val request = AiActions.testRequest(f.providers.current()!!, AiOptions.from(f.settings))
        assertEquals("POST", request.method)
        assertEquals(NetTimeouts.TEST, request.timeouts)
        assertEquals(NetRequest.TEST_LIMIT, request.responseLimit)
        assertTrue(request.connectionTest)
        f.ready("jev", "k")
        assertTrue(AiActions.testRequest(f.providers.current()!!, AiOptions.from(f.settings)).connectionTest)
    }

    @Test
    fun theTestPassesOnlyWhenACandidateCanBeParsed() {
        f.ready()
        val deepseek = f.providers.current()!!
        val good = """{"choices":[{"message":{"content":"{\"candidates\":[{\"text\":\"好\"}]}"}}]}"""
        assertTrue(AiActions.testPassed(deepseek, success(good)))
        assertFalse(AiActions.testPassed(deepseek, success("""{"choices":[]}""")))
        assertFalse(AiActions.testPassed(deepseek, success("<html>")))
        f.ready("jev", "k")
        val jev = f.providers.current()!!
        assertTrue(AiActions.testPassed(jev, success("""{"answers":{"candidate":{"type":"choice","choice":"c0"}}}""")))
        assertFalse(AiActions.testPassed(jev, success(good)))
    }
}
