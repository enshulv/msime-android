package app.msime.android.services.ai

import app.msime.android.net.NetBody
import app.msime.android.net.NetTimeouts
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class JevProtocolTest {
    private val f = AiFixture()

    private fun entry(text: String, source: String = "quanpin") = PoolEntry(text, source)

    @Test
    fun thePoolTakesWholeHanWordsOfDictionaryLikeSources() {
        val pool = JevProtocol.pool(
            listOf(
                entry("甲乙"),
                entry("丙丁", "user"),
                entry("整句", "sentence"),
                entry("甲", "quanpin"),
                entry("甲乙丙", "quanpin"),
                entry("ab", "quanpin"),
                entry("甲a", "quanpin"),
                entry("云词", "cloud"),
                entry("情绪", "emoji"),
                entry("英文", "english"),
                entry("甲乙", "user"),
                entry("𠀀𠀁")
            ),
            syllables = 2
        )
        assertEquals(listOf("甲乙", "丙丁", "整句", "𠀀𠀁"), pool)
    }

    @Test
    fun thePoolStopsAtThirtyTwo() {
        val many = (0 until 40).map { entry(String(Character.toChars(0x4e00 + it))) }
        assertEquals(32, JevProtocol.pool(many, 1).size)
    }

    @Test
    fun theRequestAsksForAChoiceAmongThePoolOrNone() {
        f.ready("jev", "k-1")
        val request = JevProtocol.request(f.providers.current()!!, listOf("甲", "乙"), listOf("jia"), "前")
        assertEquals("POST", request.method)
        assertEquals("Bearer k-1", f.authorization(request.secrets, request.endpoint))
        assertEquals(NetTimeouts.AI_SELECTOR, request.timeouts)
        val body = JSONObject(String((request.body as NetBody.Bytes).bytes, Charsets.UTF_8))
        assertEquals("jev-1.13.0", body.getString("model"))
        val state = body.getJSONObject("state")
        assertEquals("前", state.getString("preceding_text"))
        assertEquals("jia", state.getJSONArray("segmented_pinyin").getString(0))
        val question = body.getJSONObject("questions").getJSONObject("candidate")
        assertEquals("choice", question.getString("type"))
        assertTrue(question.getString("instructions").contains("none"))
        val criteria = question.getJSONObject("criteria")
        assertEquals(setOf("c0", "c1", "none"), criteria.keys().asSequence().toSet())
        assertEquals("甲", criteria.getString("c0"))
        assertEquals("乙", criteria.getString("c1"))
    }

    private fun answer(type: String, choice: String) =
        """{"answers":{"candidate":{"type":"$type","choice":"$choice"}}}"""

    @Test
    fun onlyAChoiceOfAPoolEntryIsUsed() {
        val pool = listOf("甲", "乙", "丙", "丁")
        assertEquals("丁", JevProtocol.parse(answer("choice", "c3"), pool))
        for (body in listOf(
            answer("choice", "none"),
            answer("choice", "c4"),
            answer("choice", "c-1"),
            answer("choice", "丁"),
            answer("text", "c1"),
            """{"answers":{}}""",
            "{}"
        )) {
            assertNull(body, JevProtocol.parse(body, pool))
        }
    }
}
