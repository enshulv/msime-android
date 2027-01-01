package app.msime.android.services.translation

import app.msime.android.credentials.CredentialStatus
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.Attachment
import app.msime.android.net.Endpoint
import app.msime.android.net.Exchange
import app.msime.android.net.FailureKind
import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.NetFeature
import app.msime.android.net.NetResult
import app.msime.android.net.NetTimeouts
import app.msime.android.net.SecretUse
import app.msime.android.net.save
import java.net.URLDecoder
import java.nio.file.Files
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProvidersTest {
    private var reply = "{}"
    private var status = 200
    private val server = FakeServer { exchange: Exchange -> exchange.respond(status, reply) }
    private val store = CredentialStore(Files.createTempDirectory("credentials").toFile(), softwareCipher())
    private val net = Harness(credentials = store)
    private var preferences = TranslationPreferences()
    private var ai: AiTranslationTarget? = null

    private val services by lazy {
        val base = requireNotNull(Endpoint.builtIn(server.url + "/"))
        TranslationServices(
            preferences = { preferences },
            account = { (store.status(it) as? CredentialStatus.Filled)?.lastFour },
            ai = { ai },
            epochMillis = { 1_700_000_000_000L },
            nonce = { "n-1" },
            endpoints = TranslationEndpoints(base, base, base, base)
        )
    }

    @After
    fun close() = server.close()

    private fun translate(id: String, words: List<String>, from: String = "zh", to: String = "en"): List<String?>? {
        val service = requireNotNull(services(id))
        val request = requireNotNull(service.request(words, from, to, NetTimeouts(2_000, null, 4_000)))
        assertEquals(NetFeature.TRANSLATION, request.feature)
        assertEquals("POST", request.method)
        val result = net.client.execute(request) as? NetResult.Success ?: return null
        return service.parse(String(result.body, Charsets.UTF_8), words.size)
    }

    private fun sentText() = String(server.requests.last().body, Charsets.UTF_8)

    private fun sentJson() = JSONObject(sentText())

    private fun sentForm(): Map<String, String> = sentText().split("&").associate {
        val (name, value) = it.split("=", limit = 2)
        URLDecoder.decode(name, "UTF-8") to URLDecoder.decode(value, "UTF-8")
    }

    private fun header(name: String) = server.requests.last().headers[name]

    private fun keep(name: String, value: String, address: String = server.url) {
        assertTrue(store.save(name, value, address))
    }

    private fun send(id: String): NetResult {
        val request = requireNotNull(services(id)!!.request(listOf("好"), "zh", "en", NetTimeouts(2_000, null, 4_000)))
        return net.client.execute(request)
    }

    private fun allSecrets() {
        for (name in listOf(
            "tencent_tmt.secret_id",
            "tencent_tmt.secret_key",
            "aliyun_mt.secret_id",
            "aliyun_mt.secret_key",
            "niutrans.app_id",
            "niutrans.apikey"
        )) {
            keep(name, "v")
        }
    }

    @Test
    fun noneAndUnconfiguredServicesDoNotExist() {
        for (id in listOf(
            "none",
            "tencent",
            "aliyun",
            "niutrans",
            "custom",
            "ai",
            "nonsense"
        )) {
            assertNull(id, services(id))
        }
    }

    @Test
    fun theLimitsOfEveryServiceAreTheOnesInTheSpec() {
        allSecrets()
        preferences = preferences.copy(customEndpoint = "http://192.168.1.2/translate")
        ai =
            AiTranslationTarget(
                "deepseek",
                "https://api.deepseek.com/chat/completions",
                emptyList(),
                mapOf("model" to "m")
            )
        fun limits(id: String) = services(id)!!.run { listOf(batchSize, requestMillis, budgetMillis, stopOnFailure) }
        assertEquals(listOf(1, 5_000L, 6_000L, false), limits("bilibili"))
        assertEquals(listOf(Int.MAX_VALUE, 2_000L, null, false), limits("tencent"))
        assertEquals(listOf(50, 2_500L, 6_000L, true), limits("aliyun"))
        assertEquals(listOf(1, 2_500L, 6_000L, false), limits("niutrans"))
        assertEquals(listOf(1, 2_500L, 6_000L, false), limits("custom"))
        assertEquals(listOf(Int.MAX_VALUE, 8_000L, null, false), limits("ai"))
        ai = AiTranslationTarget(
            "openai",
            "https://api.openai.com/v1/chat/completions",
            emptyList(),
            mapOf("model" to "o3", "reasoning_effort" to "low")
        )
        services.refresh()
        assertEquals(30_000L, services("ai")!!.requestMillis)
    }

    @Test
    fun bilibiliSendsAChineseInstructionWithoutCredentials() {
        reply = """{"choices":[{"message":{"content":"  hello \n"}}]}"""
        assertEquals(listOf("hello"), translate("bilibili", listOf("你好")))
        val body = sentJson()
        assertEquals("Index-Translate-2B", body.getString("model"))
        assertEquals(0, body.getInt("temperature"))
        assertEquals(128, body.getInt("max_tokens"))
        assertEquals(false, body.getBoolean("stream"))
        assertEquals(false, body.getJSONObject("chat_template_kwargs").getBoolean("enable_thinking"))
        val message = body.getJSONArray("messages").getJSONObject(0)
        assertEquals("user", message.getString("role"))
        val content = message.getString("content")
        assertTrue(content, content.endsWith("\n\n你好"))
        assertTrue(content, "中文" in content && "英语" in content)
        assertNull(header("authorization"))
    }

    @Test
    fun bilibiliIsGivenRoomToAnswerALongText() {
        reply = """{"choices":[{"message":{"content":"x"}}]}"""
        translate("bilibili", listOf("好".repeat(100)))
        assertEquals(400, sentJson().getInt("max_tokens"))
        translate("bilibili", listOf("好".repeat(1000)))
        assertEquals(2048, sentJson().getInt("max_tokens"))
    }

    @Test
    fun anUnknownBilibiliModelFallsBackToTheSmallOne() {
        preferences = preferences.copy(bilibiliModel = "other")
        reply = """{"choices":[{"message":{"content":"x"}}]}"""
        translate("bilibili", listOf("好"))
        assertEquals("Index-Translate-2B", sentJson().getString("model"))
    }

    @Test
    fun tencentSendsASignedBatch() {
        keep("tencent_tmt.secret_id", "AKIDtest")
        keep("tencent_tmt.secret_key", "SECRETtest")
        reply = """{"Response":{"TargetTextList":["hello","thanks"],"RequestId":"r"}}"""
        assertEquals(listOf("hello", "thanks"), translate("tencent", listOf("你好", "谢谢")))
        val body = sentJson()
        assertEquals("zh", body.getString("Source"))
        assertEquals("en", body.getString("Target"))
        assertEquals(0, body.getInt("ProjectId"))
        assertEquals("""["你好","谢谢"]""", body.getJSONArray("SourceTextList").toString())
        assertEquals("TextTranslateBatch", header("x-tc-action"))
        assertEquals("2018-03-21", header("x-tc-version"))
        assertEquals("1700000000", header("x-tc-timestamp"))
        assertEquals("ap-guangzhou", header("x-tc-region"))
        assertEquals("application/json; charset=utf-8", header("content-type"))
        assertEquals(
            Signing.tencentAuthorization(
                "AKIDtest",
                "SECRETtest",
                "tmt.tencentcloudapi.com",
                "TextTranslateBatch",
                server.requests.last().body,
                1_700_000_000L
            ),
            header("authorization")
        )
    }

    @Test
    fun theTencentSignatureMatchesThePublishedMethod() {
        val body = """{"Source":"zh","Target":"en","ProjectId":0,"SourceTextList":["你好"]}""".toByteArray()
        assertEquals(
            "TC3-HMAC-SHA256 Credential=AKIDtest/2023-11-14/tmt/tc3_request, " +
                "SignedHeaders=content-type;host;x-tc-action, " +
                "Signature=c1f6fb22a8d2a833cf0cf14f5ecbd1ef45878eb4958cc9f82518f686f9bb7a72",
            Signing.tencentAuthorization(
                "AKIDtest",
                "SECRETtest",
                "tmt.tencentcloudapi.com",
                "TextTranslateBatch",
                body,
                1_700_000_000L
            )
        )
    }

    @Test
    fun aTencentErrorIsNoResult() {
        allSecrets()
        reply = """{"Response":{"Error":{"Code":"AuthFailure"}}}"""
        assertNull(translate("tencent", listOf("好")))
    }

    @Test
    fun theAliyunAndNiutransSignaturesMatchThePublishedMethods() {
        assertEquals(
            "qdhU7ZFdfLejrDPAOWJ046sMtfs=",
            Signing.aliyunSignature(
                mapOf(
                    "Action" to "GetBatchTranslate",
                    "SourceText" to "{\"0\":\"你好\",\"1\":\"a b*~\"}",
                    "AccessKeyId" to "id",
                    "Timestamp" to "2023-11-14T22:13:20Z",
                    "SignatureNonce" to "n-1"
                ),
                "secret"
            )
        )
        assertEquals(
            "83532484d92adbdc6a2884d52ff74382",
            Signing.niutransAuth(
                "KEY",
                mapOf(
                    "to" to "en",
                    "from" to "zh",
                    "appId" to "APP",
                    "srcText" to "你好 世界",
                    "timestamp" to "1700000000000"
                )
            )
        )
    }

    @Test
    fun aliyunSendsASignedFormAndMapsAnswersByIndex() {
        keep("aliyun_mt.secret_id", "id")
        keep("aliyun_mt.secret_key", "secret")
        reply = """{"Code":200,"TranslatedList":[
            {"code":"200","index":"2","translated":"c"},
            {"code":"10001","index":"1","translated":"b"},
            {"code":"200","index":"0","translated":"a"}]}"""
        assertEquals(listOf("a", null, "c"), translate("aliyun", listOf("甲", "乙", "丙")))
        val form = sentForm()
        assertEquals("application/x-www-form-urlencoded", header("content-type"))
        assertEquals(
            mapOf(
                "Action" to "GetBatchTranslate", "Version" to "2018-10-12", "Format" to "JSON",
                "ApiType" to "translate_standard", "Scene" to "general", "FormatType" to "text",
                "SourceLanguage" to "zh", "TargetLanguage" to "en", "AccessKeyId" to "id",
                "SignatureMethod" to "HMAC-SHA1", "SignatureVersion" to "1.0", "SignatureNonce" to "n-1",
                "Timestamp" to "2023-11-14T22:13:20Z"
            ),
            form - "Signature" - "SourceText"
        )
        val source = JSONObject(form.getValue("SourceText"))
        assertEquals(listOf("甲", "乙", "丙"), listOf("0", "1", "2").map { source.getString(it) })
        assertEquals(Signing.aliyunSignature(form - "Signature", "secret"), form["Signature"])
    }

    @Test
    fun anAliyunTopLevelErrorVoidsTheBatch() {
        allSecrets()
        reply = """{"Code":10002,"TranslatedList":[{"code":"200","index":"0","translated":"a"}]}"""
        assertNull(translate("aliyun", listOf("甲")))
    }

    @Test
    fun niutransSignsTheRawValuesAndNeverSendsTheKey() {
        keep("niutrans.app_id", "APP")
        keep("niutrans.apikey", "KEY")
        reply = """{"tgtText":"hello world"}"""
        assertEquals(listOf("hello world"), translate("niutrans", listOf("你好 世界")))
        val form = sentForm()
        assertEquals(setOf("from", "to", "appId", "timestamp", "srcText", "authStr"), form.keys)
        assertEquals("83532484d92adbdc6a2884d52ff74382", form["authStr"])
        assertTrue("KEY" !in sentText())
    }

    @Test
    fun theSelfHostedServiceSendsUpperCaseLanguagesAndItsKeyOnlyWhenSet() {
        preferences = preferences.copy(customEndpoint = server.url + "/translate")
        reply = """{"code":200,"data":"hello"}"""
        assertEquals(listOf("hello"), translate("custom", listOf("你好")))
        val body = sentJson()
        assertEquals(listOf("你好", "ZH", "EN"), listOf("text", "source_lang", "target_lang").map { body.getString(it) })
        assertEquals("/translate", server.requests.last().target)
        assertNull(header("authorization"))
        keep("custom_translation.api_key", "k")
        services.refresh()
        translate("custom", listOf("你好"))
        assertEquals("Bearer k", header("authorization"))
    }

    @Test
    fun theSelfHostedAnswerIsFoundInTheShapesServersUse() {
        preferences = preferences.copy(customEndpoint = server.url)
        fun answer(body: String): String? {
            reply = body
            return translate("custom", listOf("好"))?.single()
        }
        assertEquals("hello", answer("""{"code":200,"data":"hello"}"""))
        assertEquals("hello", answer("""{"translations":[{"text":"hello"}]}"""))
        assertEquals("a", answer("""{"translation":{"text":"a"}}"""))
        assertEquals("b", answer("""{"result":[{"translation":"b"},{"translation":"z"}]}"""))
        assertEquals("c", answer("""{"data":{"data":"c"}}"""))
        assertNull(answer("""{"code":429,"data":"x"}"""))
        assertNull(answer("""{"other":"x"}"""))
    }

    @Test
    fun onlyHttpAddressesOfASaneLengthAreUsedForTheSelfHostedService() {
        for (address in listOf("", "ftp://host/x", "http://host/\nx", "http://host/" + "a".repeat(2048))) {
            preferences = preferences.copy(customEndpoint = address)
            services.refresh()
            assertNull(address, services("custom"))
        }
    }

    private fun useAi() {
        ai = AiTranslationTarget(
            "deepseek",
            server.url + "/chat/completions",
            listOf("Content-Type" to "application/json; charset=utf-8"),
            mapOf("model" to "m", "stream" to false, "temperature" to 0, "thinking" to mapOf("type" to "disabled")),
            SecretUse(listOf("ai.key")) { values -> Attachment(listOf("Authorization" to "Bearer ${values[0]}")) }
        )
        keep("ai.key", "t")
    }

    private fun aiAnswer(content: String, words: List<String> = listOf("甲", "乙")): List<String?>? {
        val message = JSONObject().put("content", content)
        reply = JSONObject().put("choices", JSONArray().put(JSONObject().put("message", message))).toString()
        return translate("ai", words)
    }

    @Test
    fun theAiServiceAsksForOneBatchWithTheProvidersOwnFields() {
        useAi()
        assertEquals(listOf("a", "b"), aiAnswer("""{"translations":["a","b"]}"""))
        val body = sentJson()
        assertEquals("m", body.getString("model"))
        assertEquals("disabled", body.getJSONObject("thinking").getString("type"))
        val messages = body.getJSONArray("messages")
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertTrue("\"translations\"" in messages.getJSONObject(0).getString("content"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals("""["甲","乙"]""", messages.getJSONObject(1).getString("content"))
        assertEquals("Bearer t", header("authorization"))
        assertEquals("application/json; charset=utf-8", header("content-type"))
    }

    @Test
    fun theAiAnswerIsReadInTheShapesTheSpecAllows() {
        useAi()
        assertEquals(listOf("a", "b"), aiAnswer("```json\n{\"translations\":[\"a\",\"b\"]}\n```"))
        assertEquals(listOf("a", "b"), aiAnswer("""["a","b"]"""))
        assertEquals(listOf("a", "b"), aiAnswer("""{"results":["a","b"]}"""))
        assertEquals(listOf("a", "b"), aiAnswer("""{"data":["a","b"]}"""))
        assertEquals(listOf("a", "b"), aiAnswer("a\nb"))
        assertNull(aiAnswer("""{"translations":["a"]}"""))
        assertNull(aiAnswer("{\"translations\":[\"a\",\"b\""))
        assertNull(aiAnswer("""{"translation":"a"}"""))
        assertNull(aiAnswer("only one line"))
        assertEquals(listOf("a"), aiAnswer("""{"translation":"a"}""", listOf("甲")))
        assertEquals(listOf("a"), aiAnswer("""{"text":"a"}""", listOf("甲")))
    }

    @Test
    fun cachedAnswersOfDifferentAccountsAndModelsAreKeptApart() {
        fun identity(id: String): String {
            services.refresh()
            return services(id)!!.identity
        }
        allSecrets()
        keep("aliyun_mt.secret_id", "account-one")
        keep("niutrans.app_id", "account-one")
        keep("tencent_tmt.secret_id", "account-one")
        preferences = preferences.copy(customEndpoint = server.url)
        useAi()
        val ids = listOf("bilibili", "aliyun", "niutrans", "tencent", "custom", "ai")
        val before = ids.associateWith { identity(it) }
        assertEquals(6, before.values.toSet().size)
        keep("aliyun_mt.secret_id", "two")
        keep("niutrans.app_id", "two")
        keep("tencent_tmt.secret_id", "two")
        preferences = preferences.copy(customEndpoint = server.url + "/other", bilibiliModel = "Index-Translate-9B")
        ai = ai!!.copy(body = mapOf("model" to "other"))
        for (id in ids - "tencent") assertNotEquals(id, before[id], identity(id))
        assertEquals(before["tencent"], identity("tencent"))
        assertTrue(before.values.none { "account-one" in it })
    }

    @Test
    fun aKeySavedForAnotherAddressIsNeverSent() {
        preferences = preferences.copy(customEndpoint = server.url + "/translate")
        keep("custom_translation.api_key", "k", "http://192.168.1.2/translate")
        assertEquals(FailureKind.CREDENTIAL_ORIGIN, (send("custom") as NetResult.Failure).kind)
        for (name in listOf("tencent_tmt.secret_id", "tencent_tmt.secret_key")) {
            keep(name, "v", "https://elsewhere.example.com")
        }
        assertEquals(FailureKind.CREDENTIAL_ORIGIN, (send("tencent") as NetResult.Failure).kind)
        assertTrue(server.requests.isEmpty())
    }

    @Test
    fun aRejectedRequestIsNoResult() {
        status = 500
        assertNull(translate("bilibili", listOf("好")))
    }
}
