package app.msime.android.services.voice

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.FakeSocketServer
import app.msime.android.net.Harness
import app.msime.android.net.NetRefusal
import app.msime.android.net.SocketPeer
import app.msime.android.net.save
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.VoiceSettings
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DoubaoTest {
    private val store = CredentialStore(Files.createTempDirectory("keys").toFile(), softwareCipher())
    private val net = Harness(credentials = store)
    private val sink = RecordingSink()
    private val scheduler = FakeScheduler()

    private class Frame(val type: Int, val flags: Int, val sequence: Int, val payload: ByteArray)

    private fun gzip(bytes: ByteArray) = ByteArrayOutputStream().also { out ->
        GZIPOutputStream(out).use { it.write(bytes) }
    }.toByteArray()

    private fun kind(bytes: ByteArray) = bytes[1].toInt() and 0xFF shr 4

    private fun frame(bytes: ByteArray): Frame {
        assertEquals(0x11, bytes[0].toInt())
        assertEquals(0x11, bytes[2].toInt())
        assertEquals(0, bytes[3].toInt())
        val buffer = ByteBuffer.wrap(bytes, 4, bytes.size - 4)
        val sequence = buffer.int
        val packed = ByteArray(buffer.int).also { buffer.get(it) }
        assertEquals(0, buffer.remaining())
        val payload = GZIPInputStream(packed.inputStream()).readBytes()
        return Frame(kind(bytes), bytes[1].toInt() and 0x0F, sequence, payload)
    }

    private fun result(json: String, flags: Int = 1, headerWords: Int = 1): ByteArray {
        val packed = gzip(json.toByteArray())
        val extra = (if (flags and 1 != 0) 4 else 0) + (if (flags and 4 != 0) 4 else 0)
        val buffer = ByteBuffer.allocate(headerWords * 4 + extra + 4 + packed.size)
        buffer.put((0x10 or headerWords).toByte()).put((0x90 or flags).toByte()).put(0x11).put(0)
        repeat((headerWords - 1) * 4 + extra) { buffer.put(0) }
        return buffer.putInt(packed.size).put(packed).array()
    }

    private fun text(words: String) = """{"result":{"text":"$words"}}"""

    private fun error(code: Int, message: String): ByteArray {
        val packed = gzip(message.toByteArray())
        return ByteBuffer.allocate(12 + packed.size)
            .put(0x11).put(0xF0.toByte()).put(0x11).put(0)
            .putInt(code).putInt(packed.size).put(packed).array()
    }

    private fun config(
        endpoint: String,
        token: String = "token-1",
        appId: String = "",
        authMode: String? = "api_key",
        secondPass: Boolean = false,
        table: String = "",
        keyedFor: String = endpoint
    ): DoubaoConfig {
        store.save(TOKEN, token, keyedFor)
        store.save(APP_ID, appId, keyedFor)
        return DoubaoConfig(
            endpoint, TOKEN, APP_ID, appId.isNotEmpty(), authMode, "volc.seedasr.sauc.duration",
            itn = true, punctuation = true, smoothing = false, secondPass = secondPass, boostingTable = table
        )
    }

    private fun recognizer(config: DoubaoConfig) = Doubao(config, net.client, scheduler)

    private fun open(server: FakeSocketServer, config: DoubaoConfig = config(server.url)) =
        recognizer(config).open(sink)

    private fun firstRequest(server: FakeSocketServer): JSONObject {
        val first = frame(server.nextMessage())
        assertEquals(1, first.type)
        assertEquals(1, first.flags)
        assertEquals(1, first.sequence)
        return JSONObject(String(first.payload))
    }

    @Test
    fun theFirstFrameDescribesTheAudioAndTheOptions() {
        FakeSocketServer().use { server ->
            open(server)
            val json = firstRequest(server)
            val audio = json.getJSONObject("audio")
            assertEquals("pcm", audio.getString("format"))
            assertEquals("raw", audio.getString("codec"))
            assertEquals(16000, audio.getInt("rate"))
            assertEquals(16, audio.getInt("bits"))
            assertEquals(1, audio.getInt("channel"))
            val request = json.getJSONObject("request")
            assertEquals("bigmodel", request.getString("model_name"))
            assertTrue(request.getBoolean("enable_itn"))
            assertTrue(request.getBoolean("enable_punc"))
            assertFalse(request.getBoolean("enable_ddc"))
            assertFalse(request.getBoolean("show_utterances"))
            assertEquals("full", request.getString("result_type"))
            assertEquals(800, request.getInt("end_window_size"))
            assertEquals(1000, request.getInt("force_to_speech_time"))
            assertFalse(request.has("enable_nonstream"))
            assertFalse(request.has("corpus"))
            val user = json.getJSONObject("user")
            assertEquals(1, user.length())
            assertEquals("msime-android", user.getString("uid"))
        }
    }

    @Test
    fun theSecondPassNeedsTheAsyncAddressAndTheTableIsSentWhenSet() {
        FakeSocketServer().use { server ->
            open(server, config("${server.url}/bigmodel_async", secondPass = true, table = "table-9"))
            val request = firstRequest(server).getJSONObject("request")
            assertTrue(request.getBoolean("enable_nonstream"))
            assertEquals("table-9", request.getJSONObject("corpus").getString("boosting_table_id"))
            open(server, config("${server.url}/bigmodel", secondPass = true))
            assertFalse(firstRequest(server).getJSONObject("request").has("enable_nonstream"))
        }
    }

    @Test
    fun audioGoesInTwoHundredMillisecondFramesAndTheLastIsNegative() {
        FakeSocketServer().use { server ->
            val recognition = open(server)
            firstRequest(server)
            val pcm = ByteArray(15_000) { (it % 251).toByte() }
            recognition.feed(pcm.copyOfRange(0, 1000))
            recognition.feed(pcm.copyOfRange(1000, 15_000))
            recognition.finish()
            val frames = List(3) { frame(server.nextMessage()) }
            assertEquals(listOf(2, 2, 2), frames.map { it.type })
            assertEquals(listOf(1, 1, 3), frames.map { it.flags })
            assertEquals(listOf(2, 3, -4), frames.map { it.sequence })
            assertEquals(listOf(6400, 6400, 2200), frames.map { it.payload.size })
            assertArrayEquals(pcm, frames.fold(ByteArray(0)) { all, next -> all + next.payload })
        }
    }

    @Test
    fun theHeadersFollowTheWayOfSigningIn() {
        val cases = listOf(
            Triple("api_key", "app", false),
            Triple("legacy", "app", true),
            Triple(null, "app", true),
            Triple(null, "", false)
        )
        for ((mode, appId, legacy) in cases) {
            FakeSocketServer().use { server ->
                open(server, config(server.url, appId = appId, authMode = mode))
                server.nextMessage()
                val headers = server.handshakes.element()
                assertEquals(if (legacy) null else "token-1", headers["x-api-key"])
                assertEquals(if (legacy) appId else null, headers["x-api-app-key"])
                assertEquals(if (legacy) "token-1" else null, headers["x-api-access-key"])
                assertEquals("volc.seedasr.sauc.duration", headers["x-api-resource-id"])
                assertEquals(36, headers.getValue("x-api-request-id").length)
            }
        }
    }

    @Test
    fun eachResultReplacesTheOneBeforeAndTheLastIsFinal() {
        var audioFrames = 0
        FakeSocketServer { peer, bytes ->
            if (kind(bytes) == 2) {
                when (++audioFrames) {
                    1 -> peer.send(result(text("今天天气")))

                    2 -> peer.send(
                        result("""{"result":[{"text":"今天天气"},{"text":"很好"}]}""", flags = 5, headerWords = 2)
                    )

                    3 -> peer.send(result("""{"payload_msg":{"result":{"text":"今天天气很好。"}}}""", flags = 3))
                }
            }
        }.use { server ->
            val recognition = open(server)
            recognition.feed(ByteArray(12_800))
            assertEquals("partial:今天天气", sink.next())
            assertEquals("partial:今天天气很好", sink.next())
            recognition.finish()
            assertEquals("final:今天天气很好。", sink.next())
            assertNotNull(server.closed.poll(5, TimeUnit.SECONDS))
            assertNull(sink.events.poll(200, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun anErrorFrameShowsItsCodeAndGivesNoText() {
        FakeSocketServer { peer, bytes ->
            if (kind(bytes) == 1) {
                peer.send(result(text("甲")))
                peer.send(error(45000001, "invalid request"))
            }
        }.use { server ->
            open(server)
            assertEquals("partial:甲", sink.next())
            assertEquals(VoiceStatus.Failed("Doubao 45000001"), sink.next())
        }
    }

    @Test
    fun aDropAfterSomeTextKeepsItAsIncomplete() {
        FakeSocketServer { peer, bytes ->
            if (kind(bytes) == 1) {
                peer.send(result(text("前半句")))
                peer.drop()
            }
        }.use { server ->
            open(server)
            assertEquals("partial:前半句", sink.next())
            assertEquals("incomplete:前半句", sink.next())
        }
    }

    @Test
    fun aConnectionThatCannotBeMadeNamesWhatToCheck() {
        for ((mode, problem) in listOf(
            "api_key" to VoiceProblem.DOUBAO_KEY_REJECTED,
            "legacy" to VoiceProblem.DOUBAO_LEGACY_REJECTED
        )) {
            FakeSocketServer(status = 401).use { server ->
                open(server, config(server.url, appId = "app", authMode = mode))
                assertEquals(VoiceStatus.Problem(problem), sink.next())
            }
        }
    }

    @Test
    fun aRefusalByTheGateIsNotAConnectionProblem() {
        net.refusal = NetRefusal.SENSITIVE_INPUT
        FakeSocketServer().use { server ->
            open(server)
            assertEquals(VoiceStatus.Problem(VoiceProblem.CLOUD_BLOCKED), sink.next())
        }
    }

    @Test
    fun anUnusableAddressIsAMissingEndpoint() {
        recognizer(config("")).open(sink)
        assertEquals(VoiceStatus.Problem(VoiceProblem.ENDPOINT_MISSING), sink.next())
    }

    @Test
    fun thirtySecondsOfSilenceFromTheServerAfterFinishingTimesOut() {
        FakeSocketServer().use { server ->
            val recognition = open(server)
            server.nextMessage()
            scheduler.advance(60_000)
            assertNull(sink.events.poll())
            recognition.finish()
            scheduler.advance(29_999)
            assertNull(sink.events.poll())
            scheduler.advance(1)
            assertEquals(VoiceStatus.Problem(VoiceProblem.TIMED_OUT), sink.next())
        }
    }

    @Test
    fun cancellingClosesTheConnectionWithoutAnyEvent() {
        FakeSocketServer().use { server ->
            val recognition = open(server)
            server.nextMessage()
            recognition.cancel()
            recognition.feed(ByteArray(12_800))
            assertNotNull(server.closed.poll(5, TimeUnit.SECONDS))
            assertNull(sink.events.poll())
        }
    }

    @Test
    fun testingAConfigurationRunsOneSecondOfSilenceThroughIt() {
        var samples = 0
        FakeSocketServer { peer, bytes ->
            if (kind(bytes) == 2) {
                samples += frame(bytes).payload.size
                if (bytes[1].toInt() and 0x0F == 3) peer.send(result(text(""), flags = 3))
            }
        }.use { server ->
            val outcome = LinkedBlockingQueue<List<VoiceStatus?>>()
            probeRecognizer(recognizer(config(server.url))) { outcome.add(listOf(it)) }
            assertEquals(listOf<VoiceStatus?>(null), outcome.poll(5, TimeUnit.SECONDS))
            assertEquals(BYTES_PER_SECOND, samples)
        }
    }

    @Test
    fun aKeyEnteredForAnotherAddressIsNotBlamedOnTheKeyItself() {
        FakeSocketServer().use { server ->
            open(server, config(server.url, keyedFor = "https://elsewhere.example"))

            assertEquals(VoiceStatus.Problem(VoiceProblem.KEY_ORIGIN), sink.next())
            assertTrue(server.handshakes.isEmpty())
        }
    }

    @Test
    fun theOldSignInNeedsBothTheAppIdAndTheToken() {
        FakeSocketServer().use { server ->
            open(server, config(server.url, appId = "", authMode = "legacy"))

            assertEquals(VoiceStatus.Problem(VoiceProblem.TOKEN_MISSING), sink.next())
            assertTrue(server.handshakes.isEmpty())
        }
    }

    private companion object {
        val TOKEN = SecretKeys.VoiceInputAsrTokenDoubao.KEY
        val APP_ID = SecretKeys.VoiceInputAsrAppKey.KEY
    }

    @Test
    fun theNumberPunctuationAndSmoothingSettingsReachTheRequest() {
        FakeSocketServer().use { server ->
            val voice = VoiceSettings(net.settings)
            voice.setAsrProvider(AsrProvider.DOUBAO)
            voice.setAsrEndpoint(server.url)
            store.save(SecretKeys.VoiceInputAsrTokenDoubao.KEY, "token-1", server.url)
            val services = VoiceServices(voice, store, net.client, { it.run() }, scheduler)

            fun asked(itn: Boolean, punctuation: Boolean, smoothing: Boolean): List<Boolean> {
                net.settings.setBool(SettingKeys.VoiceInputDoubaoEnableItn.STORAGE, itn)
                net.settings.setBool(SettingKeys.VoiceInputDoubaoEnablePunc.STORAGE, punctuation)
                net.settings.setBool(SettingKeys.VoiceInputDoubaoEnableDdc.STORAGE, smoothing)
                services.plan(false).recognizer.open(sink)
                val request = firstRequest(server).getJSONObject("request")
                return listOf("enable_itn", "enable_punc", "enable_ddc").map(request::getBoolean)
            }

            for (changed in listOf(listOf(false, true, false), listOf(true, false, false), listOf(true, true, true))) {
                assertEquals(changed, asked(changed[0], changed[1], changed[2]))
            }
        }
    }
}
