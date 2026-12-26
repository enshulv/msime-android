package app.msime.android.services.voice

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.FailureReason
import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.NetRefusal
import app.msime.android.net.save
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SecretKeys
import java.nio.file.Files
import java.util.concurrent.Executor
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TranscriptionTest {
    private val store = CredentialStore(Files.createTempDirectory("keys").toFile(), softwareCipher())
    private val net = Harness(credentials = store)
    private val sink = RecordingSink()
    private val pauses = mutableListOf<Long>()

    private fun transcriber(
        url: String,
        provider: AsrProvider = AsrProvider.OPENAI,
        model: String = "whisper-1",
        language: String = "zh-cn",
        background: Executor = Executor { it.run() },
        keyedFor: String? = url
    ): Transcription {
        keyedFor?.let { store.save(KEY, "secret-token", it) }
        return Transcription(
            TranscriptionConfig(provider, "$url/v1/audio/transcriptions", model, KEY, language),
            net.client,
            background,
            pause = { _, millis -> pauses.add(millis) }
        )
    }

    private fun speak(transcriber: Transcription, seconds: Double = 1.0, marker: Byte = 7) {
        val recognition = transcriber.open(sink)
        val half = ByteArray((seconds * BYTES_PER_SECOND / 2).toInt()) { marker }
        recognition.feed(half)
        recognition.feed(half)
        recognition.finish()
    }

    private fun answering(status: Int, body: String) = FakeServer { it.respond(status, body) }

    private class Part(val headers: String, val content: ByteArray)

    private fun parts(body: ByteArray, contentType: String): Map<String, Part> {
        assertTrue(contentType.startsWith("multipart/form-data; boundary="))
        val boundary = "--" + contentType.substringAfter("boundary=")
        val text = String(body, Charsets.ISO_8859_1)
        assertTrue(text.endsWith("$boundary--\r\n"))
        return text.removeSuffix("$boundary--\r\n").split("$boundary\r\n").drop(1).associate { chunk ->
            val headers = chunk.substringBefore("\r\n\r\n")
            val content = chunk.substringAfter("\r\n\r\n").removeSuffix("\r\n")
            headers.substringAfter("name=\"").substringBefore('"') to
                Part(headers, content.toByteArray(Charsets.ISO_8859_1))
        }
    }

    private fun little(bytes: ByteArray, at: Int, count: Int): Int =
        (0 until count).fold(0) { value, index -> value or (bytes[at + index].toInt() and 0xFF shl 8 * index) }

    private fun sentParts(server: FakeServer): Map<String, Part> {
        val request = server.requests.single()
        return parts(request.body, request.headers.getValue("content-type"))
    }

    private fun audio(server: FakeServer): ByteArray = sentParts(server).getValue("file").content

    @Test
    fun uploadsOneWavWithModelAndLanguage() {
        answering(200, """{"text":"今天开会"}""").use { server ->
            speak(transcriber(server.url))
            assertEquals("final:今天开会", sink.next())
            val request = server.requests.single()
            assertEquals("POST", request.method)
            assertEquals("Bearer secret-token", request.headers["authorization"])
            assertNull(request.headers["expect"])
            val parts = sentParts(server)
            assertEquals(setOf("model", "language", "file"), parts.keys)
            assertEquals("whisper-1", String(parts.getValue("model").content))
            assertEquals("zh", String(parts.getValue("language").content))
            val file = parts.getValue("file")
            assertTrue(file.headers.contains("filename=\"audio.wav\""))
            assertTrue(file.headers.contains("Content-Type: audio/wav"))
            val wav = file.content
            assertEquals("RIFF", String(wav, 0, 4))
            assertEquals("WAVE", String(wav, 8, 4))
            assertEquals(wav.size - 8, little(wav, 4, 4))
            assertEquals(1, little(wav, 20, 2))
            assertEquals(1, little(wav, 22, 2))
            assertEquals(16_000, little(wav, 24, 4))
            assertEquals(32_000, little(wav, 28, 4))
            assertEquals(16, little(wav, 34, 2))
            assertEquals("data", String(wav, 36, 4))
            assertEquals(BYTES_PER_SECOND, little(wav, 40, 4))
            assertEquals(44 + BYTES_PER_SECOND, wav.size)
        }
    }

    @Test
    fun languageFollowsTheSetting() {
        for ((setting, sent) in listOf("en" to "en", "auto" to null)) {
            answering(200, """{"text":"a"}""").use { server ->
                speak(transcriber(server.url, language = setting))
                assertEquals(sent, sentParts(server)["language"]?.let { String(it.content) })
            }
        }
    }

    @Test
    fun siliconflowPadsBothEndsAndSendsNoLanguage() {
        answering(200, """{"text":"a"}""").use { server ->
            speak(transcriber(server.url, AsrProvider.SILICONFLOW))
            assertFalse("language" in sentParts(server))
            val wav = audio(server)
            val pad = BYTES_PER_SECOND / 5
            assertEquals(44 + BYTES_PER_SECOND + 2 * pad, wav.size)
            assertTrue(wav.copyOfRange(44, 44 + pad).all { it == 0.toByte() })
            assertEquals(7.toByte(), wav[44 + pad])
            assertTrue(wav.copyOfRange(wav.size - pad, wav.size).all { it == 0.toByte() })
        }
    }

    @Test
    fun siliconflowStretchesShortAudioToOneSecond() {
        answering(200, """{"text":"a"}""").use { server ->
            speak(transcriber(server.url, AsrProvider.SILICONFLOW), seconds = 0.3)
            assertEquals(44 + BYTES_PER_SECOND, audio(server).size)
        }
    }

    @Test
    fun siliconflowRetriesAServerErrorOnce() {
        answering(503, "busy").use { server ->
            speak(transcriber(server.url, AsrProvider.SILICONFLOW))
            assertEquals(VoiceStatus.Rejected(FailureReason.SERVER, 503, ""), sink.next())
            assertEquals(2, server.requests.size)
            assertEquals(listOf(400L), pauses)
        }
    }

    @Test
    fun siliconflowRetriesAFailedConnectionOnce() {
        speak(transcriber("http://127.0.0.1:1", AsrProvider.SILICONFLOW))
        assertEquals(VoiceStatus.Problem(VoiceProblem.UNREACHABLE), sink.next())
        assertEquals(listOf(400L), pauses)
    }

    @Test
    fun aRejectionOrAnotherProviderIsNotRetried() {
        for ((provider, status, reason) in listOf(
            Triple(AsrProvider.SILICONFLOW, 429, FailureReason.QUOTA),
            Triple(AsrProvider.OPENAI, 503, FailureReason.SERVER)
        )) {
            answering(status, "").use { server ->
                speak(transcriber(server.url, provider))
                assertEquals(VoiceStatus.Rejected(reason, status, ""), sink.next())
                assertEquals(1, server.requests.size)
            }
        }
        assertEquals(emptyList<Long>(), pauses)
    }

    @Test
    fun textIsTakenFromTheFirstFieldThatHasIt() {
        for ((body, text) in listOf(
            """{"text":"甲"}""" to "甲",
            """{"text":"","transcription":"乙"}""" to "乙",
            """{"result":{"text":"丙"}}""" to "丙",
            """{"text":""}""" to ""
        )) {
            answering(200, body).use { server ->
                speak(transcriber(server.url))
                assertEquals("final:$text", sink.next())
            }
        }
    }

    @Test
    fun anAnswerWithoutTextFails() {
        for (body in listOf("""{"status":"ok"}""", "<html>")) {
            answering(200, body).use { server ->
                speak(transcriber(server.url))
                assertEquals(VoiceStatus.Problem(VoiceProblem.BAD_RESPONSE), sink.next())
            }
        }
    }

    @Test
    fun aRejectionKeepsOnlyTheReasonTheStatusAndAListedCode() {
        for ((body, code) in listOf(
            """{"error":{"code":"invalid_api_key","message":"sk-secret-token is wrong"}}""" to "invalid_api_key",
            """{"error":"secret-token"}""" to "",
            """{"code":"secret-token"}""" to ""
        )) {
            answering(401, body).use { server ->
                speak(transcriber(server.url))
                assertEquals(VoiceStatus.Rejected(FailureReason.KEY, 401, code), sink.next())
            }
        }
    }

    @Test
    fun anOversizedAnswerFails() {
        answering(200, """{"text":"${"x".repeat(1 shl 20)}"}""").use { server ->
            speak(transcriber(server.url))
            assertEquals(VoiceStatus.Problem(VoiceProblem.BAD_RESPONSE), sink.next())
        }
    }

    @Test
    fun nothingIsSentWhenTheGateRefuses() {
        net.refusal = NetRefusal.SENSITIVE_INPUT
        answering(200, """{"text":"a"}""").use { server ->
            speak(transcriber(server.url))
            assertEquals(VoiceStatus.Problem(VoiceProblem.CLOUD_BLOCKED), sink.next())
            assertEquals(0, server.requests.size)
        }
    }

    @Test
    fun anUnusableAddressIsAMissingEndpoint() {
        speak(transcriber("http://[bad"))
        assertEquals(VoiceStatus.Problem(VoiceProblem.ENDPOINT_MISSING), sink.next())
    }

    @Test
    fun cancellingStopsTheUploadWithoutAnyResult() {
        FakeServer { it.clientCloses(5_000) }.use { server ->
            val workers = mutableListOf<Thread>()
            val recognition = transcriber(server.url, background = { task -> workers.add(thread { task.run() }) })
                .open(sink)
            recognition.feed(ByteArray(BYTES_PER_SECOND))
            recognition.finish()
            assertTrue(server.awaitRequests(1))
            recognition.cancel()
            workers.single().join(3_000)
            assertFalse(workers.single().isAlive)
            assertEquals(0, sink.events.size)
        }
    }

    @Test
    fun anUploadStoppedByTheRequestLayerStillEndsTheRecognition() {
        FakeServer { it.clientCloses(5_000) }.use { server ->
            val workers = mutableListOf<Thread>()
            val recognition = transcriber(server.url, background = { task -> workers.add(thread { task.run() }) })
                .open(sink)
            recognition.feed(ByteArray(BYTES_PER_SECOND))
            recognition.finish()
            assertTrue(server.awaitRequests(1))
            net.client.cancelInput()
            assertEquals("final:", sink.next())
        }
    }

    @Test
    fun theLogHasNeitherTheKeyNorTheWords() {
        answering(200, """{"text":"秘密内容"}""").use { server ->
            speak(transcriber(server.url))
            sink.next()
            assertTrue(net.log.isNotEmpty())
            assertTrue(net.log.none { "secret-token" in it || "秘密内容" in it })
        }
    }

    @Test
    fun aKeyEnteredForAnotherAddressIsNotSentAndSaysSo() {
        answering(200, """{"text":"x"}""").use { server ->
            speak(transcriber(server.url, keyedFor = "https://elsewhere.example"))

            assertEquals(VoiceStatus.Problem(VoiceProblem.KEY_ORIGIN), sink.next())
            assertTrue(server.requests.isEmpty())
        }
    }

    @Test
    fun withoutAStoredKeyNothingIsSent() {
        answering(200, """{"text":"x"}""").use { server ->
            speak(transcriber(server.url, keyedFor = null))

            assertEquals(VoiceStatus.Problem(VoiceProblem.TOKEN_MISSING), sink.next())
            assertTrue(server.requests.isEmpty())
        }
    }

    private companion object {
        val KEY = SecretKeys.VoiceInputAsrTokenOpenai.KEY
    }
}
