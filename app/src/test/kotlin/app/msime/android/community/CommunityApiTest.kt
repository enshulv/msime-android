package app.msime.android.community

import app.msime.android.net.NetRefusal
import app.msime.android.net.NetTimeouts
import app.msime.android.skin.SkinDesign
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun <T> Answer<T>.got(): T = (this as? Answer.Got<T>)?.value ?: error("expected a value, got $this")

private fun Answer<*>.error(): CommunityError = (this as? Answer.Failed)?.error ?: error("expected failure, got $this")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CommunityApiTest {
    private fun serve(status: Int, body: String) = CommunityFake { it.respond(status, body) }

    @Test
    fun aPageLongerThanTheServiceEverSendsIsNotTaken() {
        fun skins(count: Int) = Array<Any>(count) { skinJson(id = "11111111-2222-3333-4444-%012d".format(it + 1)) }
        serve(200, pageJson("skins", false, *skins(21))).use {
            assertEquals(CommunityError.BAD_RESPONSE, it.api.skins(Search(), 0).error())
        }
        serve(200, pageJson("skins", false, *skins(20))).use {
            assertEquals(20, it.api.skins(Search(), 0).got().works.size)
        }
    }

    @Test
    fun anAnswerNestedTooDeepFailsInsteadOfEndingTheProcess() {
        val deep = "[".repeat(100_000) + "]".repeat(100_000)
        serve(200, """{"skins":$deep,"items":$deep}""").use {
            assertEquals(CommunityError.BAD_RESPONSE, it.api.skins(Search(), 0).error())
            assertEquals(CommunityError.BAD_RESPONSE, it.api.resources(ResourceKind.PHRASE, Search(), 0).error())
        }
    }

    @Test
    fun anAnswerWithTooManyElementsIsNotBuilt() {
        val many = "{},".repeat(150_000) + "{}"
        serve(200, """{"items":[],"padding":[$many],"has_more":false}""").use {
            assertEquals(CommunityError.BAD_RESPONSE, it.api.resources(ResourceKind.PHRASE, Search(), 0).error())
        }
    }

    @Test
    fun aSharedSkinIsReadAsACommunitySkinByTheShippedReader() {
        val loud = JSONObject().put("soundPack", "mechanical")
        val broken = JSONObject().put("background", "not a colour")
        val items = arrayOf<Any>(skinJson(design = loud), skinJson(id = OTHER_WORK, design = broken))
        serve(200, pageJson("skins", false, *items)).use {
            val shipped = CommunityApi(it.server.url, "1.2.3", it.harness.client::execute, it.account)
            val work = shipped.skins(Search(), 0).got().works.single()
            assertEquals(WORK, work.id)
            assertEquals(SkinDesign.DEFAULT_SOUND_PACK, work.design.soundPack)
        }
    }

    @Test
    fun noRequestMayLastForever() {
        val request = communityRequest("https://api.msime.app", "1", "/v1/community/skins?offset=0")
        assertEquals(NetTimeouts.COMMUNITY, request.timeouts)
        assertNotNull(request.timeouts.totalMillis)
    }

    @Test
    fun aSkinPageBecomesWorksWithTheirDesigns() {
        serve(200, pageJson("skins", true, skinJson())).use {
            val page = it.api.skins(Search(), 0).got()
            assertEquals(
                listOf(SkinWork(WORK, "竹影", "说明", "作者", SkinCategory.NATURE, 3, SkinDesign(background = 7))),
                page.works
            )
            assertEquals(1, page.received)
            assertTrue(page.hasMore)
            assertEquals(listOf("GET /v1/community/skins?offset=0&include=category"), it.lines)
        }
    }

    @Test
    fun searchAndCategoryAreSentEncoded() {
        serve(200, pageJson("skins", false)).use {
            it.api.skins(Search("蓝 色&", SkinCategory.GUOFENG), 40).got()
            assertEquals(
                listOf(
                    "GET /v1/community/skins?offset=40&q=%E8%93%9D%20%E8%89%B2%26&include=category&category=guofeng"
                ),
                it.lines
            )
        }
    }

    @Test
    fun aSearchLongerThanTheServiceTakesIsCutOnACharacter() {
        serve(200, pageJson("skins", false)).use {
            it.api.skins(Search("水".repeat(60)), 0).got()
            val sent = it.requests.single().target.substringAfter("q=").substringBefore('&')
            assertEquals("%E6%B0%B4".repeat(42), sent)
        }
    }

    @Test
    fun browsingCarriesNothingThatNamesThePersonOrTheDevice() {
        serve(200, pageJson("skins", false)).use {
            it.api.skins(Search(), 0)
            it.api.skin(WORK)
            it.api.resources(ResourceKind.DICTIONARY, Search(), 0)
            assertEquals(3, it.requests.size)
            for (seen in it.requests) {
                assertEquals(
                    seen.target,
                    setOf("host", "connection", "accept", "accept-encoding", "user-agent"),
                    seen.headers.keys
                )
                assertEquals("msime-android/1.2.3", seen.headers["user-agent"])
                assertEquals(0, seen.body.size)
            }
        }
    }

    @Test
    fun aBadEntryIsSkippedButStillCountsForTheOffset() {
        val bad = listOf<Any>(
            skinJson(id = "not-a-uuid"),
            skinJson(id = "00000000-0000-0000-0000-000000000000"),
            skinJson(name = ""),
            skinJson(name = "名".repeat(33)),
            skinJson(name = "换\n行"),
            skinJson().put("author", ""),
            skinJson().put("description", "长".repeat(281)),
            skinJson(design = JSONObject().put("broken", true)),
            skinJson().put("design", "text"),
            JSONObject(),
            "not an object"
        )
        val good = skinJson(id = OTHER_WORK).put("category", "unheard").put("surprise", 1)
        serve(200, pageJson("skins", true, *(bad + good).toTypedArray())).use {
            val page = it.api.skins(Search(), 0).got()
            assertEquals(listOf(OTHER_WORK), page.works.map(SkinWork::id))
            assertEquals(SkinCategory.OTHER, page.works.single().category)
            assertEquals(bad.size + 1, page.received)
        }
    }

    @Test
    fun aPageThatIsNotTheExpectedShapeFailsAsAWhole() {
        for (body in listOf("<html>", "{}", """{"skins":{}}""", "[]")) {
            serve(200, body).use { assertEquals(body, CommunityError.BAD_RESPONSE, it.api.skins(Search(), 0).error()) }
        }
    }

    @Test
    fun anAnswerOverTheSizeLimitIsNotRead() {
        serve(200, " ".repeat(5 shl 20) + pageJson("skins", false)).use {
            assertEquals(CommunityError.BAD_RESPONSE, it.api.skins(Search(), 0).error())
        }
    }

    @Test
    fun eachFailureHasItsOwnReason() {
        val cases = mapOf(
            429 to CommunityError.RATE_LIMITED,
            404 to CommunityError.GONE,
            503 to CommunityError.SERVER,
            500 to CommunityError.SERVER,
            302 to CommunityError.SERVER,
            400 to CommunityError.SERVER
        )
        for ((status, expected) in cases) {
            serve(status, """{"error":{"code":"x","message":"x"}}""").use {
                assertEquals("$status", expected, it.api.skins(Search(), 0).error())
                assertEquals("one request, no retry", 1, it.requests.size)
            }
        }
    }

    @Test
    fun noServerAtAllReadsAsOffline() {
        val fake = serve(200, "")
        fake.close()
        assertEquals(CommunityError.OFFLINE, fake.api.skins(Search(), 0).error())
    }

    @Test
    fun withoutConsentNothingIsSent() {
        serve(200, pageJson("skins", false)).use {
            it.harness.refusal = NetRefusal.NEEDS_CONSENT
            assertEquals(CommunityError.NOT_ALLOWED, it.api.skins(Search(), 0).error())
            assertEquals(CommunityError.NOT_ALLOWED, it.api.skin(WORK).error())
            assertEquals(CommunityError.NOT_ALLOWED, it.api.resources(ResourceKind.PHRASE, Search(), 0).error())
            assertEquals(CommunityError.NOT_ALLOWED, it.api.downloadSkin(WORK).error())
            assertEquals(0, it.server.connections.get())
            assertEquals(false, it.account.exists())
        }
    }

    @Test
    fun resourcesCarryTheirContentByKind() {
        val phrases = JSONObject().put(
            "phrases",
            JSONArray()
                .put(JSONObject().put("text", "第一行\n第二行").put("group", "问候"))
                .put(JSONObject().put("text", "   "))
                .put(JSONObject().put("text", "带\t制表"))
                .put(JSONObject().put("text", "长".repeat(2001)))
                .put(JSONObject().put("text", "好的").put("group", ""))
                .put(JSONObject().put("text", "好的"))
        )
        serve(200, pageJson("items", false, resourceJson("phrase", phrases, revision = 4))).use {
            val work = it.api.resources(ResourceKind.PHRASE, Search("好"), 0).got().works.single()
            assertEquals(ResourceContent.Phrases(listOf("第一行\n第二行", "好的")), work.content)
            assertEquals(4L, work.revision)
            assertEquals(listOf("GET /v1/community/resources?kind=phrase&offset=0&q=%E5%A5%BD"), it.lines)
        }
        val words = wordsContent("dai'ma" to "代码", "" to "空码", "a" to "控\u0001制", "dai'ma" to "代码")
        serve(200, pageJson("items", false, resourceJson("dictionary", words))).use {
            val work = it.api.resources(ResourceKind.DICTIONARY, Search(), 0).got().works.single()
            assertEquals(ResourceContent.Words(listOf(SharedWord("pinyin", "dai'ma", "代码", 5))), work.content)
        }
    }

    @Test
    fun aResourceOfAnotherKindOrWithNothingUsableIsSkipped() {
        val items = arrayOf<Any>(
            resourceJson("reply", JSONObject().put("prompt", "回")),
            resourceJson("dictionary", JSONObject().put("entries", JSONArray())),
            resourceJson("dictionary", JSONObject()),
            resourceJson("dictionary", wordsContent("a" to "甲"), revision = 0),
            resourceJson("dictionary", wordsContent("ni" to "你"), id = OTHER_WORK)
        )
        serve(200, pageJson("items", false, *items)).use {
            val page = it.api.resources(ResourceKind.DICTIONARY, Search(), 0).got()
            assertEquals(listOf(OTHER_WORK), page.works.map(ResourceWork::id))
            assertEquals(5, page.received)
        }
    }

    @Test
    fun anIdThatIsNotAUuidNeverReachesThePath() {
        serve(200, "{}").use {
            for (id in listOf("../auth/login", "a", "")) {
                assertEquals(CommunityError.GONE, it.api.skin(id).error())
                assertEquals(CommunityError.GONE, it.api.downloadSkin(id).error())
            }
            assertEquals(0, it.server.connections.get())
        }
    }

    @Test
    fun aDownloadUsesTheDeviceAccountAndSendsNothingElse() {
        val accounts = AccountServer { exchange -> exchange.respond(200, """{"design":{"background":9}}""") }
        CommunityFake(accounts::answer).use {
            assertEquals(SkinDesign(background = 9), it.api.downloadSkin(WORK).got())
            assertEquals(
                listOf(
                    "POST /v1/auth/challenges",
                    "POST /v1/auth/login",
                    "POST /v1/community/skins/$WORK/download"
                ),
                it.lines
            )
            val download = it.requests.last()
            assertEquals("Bearer access-1", download.headers["authorization"])
            assertEquals(0, download.body.size)
            assertEquals(
                setOf(
                    "host",
                    "connection",
                    "accept",
                    "accept-encoding",
                    "user-agent",
                    "authorization",
                    "content-length"
                ),
                download.headers.keys
            )
        }
    }

    @Test
    fun aDownloadThatCannotBeCountedStillFetchesTheDesign() {
        val failures = listOf<(AccountServer) -> Unit>({ it.loginStatus = 429 }, { it.loginStatus = 403 }, { })
        for ((index, arrange) in failures.withIndex()) {
            val accounts = AccountServer { exchange ->
                if (exchange.request.method == "POST") {
                    exchange.respond(503, "")
                } else {
                    exchange.respond(200, skinJson().toString())
                }
            }
            arrange(accounts)
            CommunityFake(accounts::answer).use {
                assertEquals("case $index", SkinDesign(background = 7), it.api.downloadSkin(WORK).got())
                assertEquals("GET /v1/community/skins/$WORK?include=category", it.lines.last())
                assertNull(it.requests.last().headers["authorization"])
            }
        }
    }

    @Test
    fun aWorkTakenDownIsGone() {
        val accounts = AccountServer { it.respond(404, """{"error":{"code":"skin_not_found"}}""") }
        CommunityFake(accounts::answer).use { assertEquals(CommunityError.GONE, it.api.downloadSkin(WORK).error()) }
    }

    @Test
    fun aDesignThatDoesNotPassTheCheckIsNotHandedOut() {
        val accounts = AccountServer { exchange ->
            val design = """{"broken":true}"""
            val body = if (exchange.request.method == "POST") {
                """{"design":$design}"""
            } else {
                skinJson(design = JSONObject(design)).toString()
            }
            exchange.respond(200, body)
        }
        CommunityFake(accounts::answer).use {
            assertEquals(CommunityError.BAD_RESPONSE, it.api.downloadSkin(WORK).error())
        }
    }
}
