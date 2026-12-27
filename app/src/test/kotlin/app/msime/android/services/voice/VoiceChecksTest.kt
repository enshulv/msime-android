package app.msime.android.services.voice

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.softwareCipher
import app.msime.android.net.FailureReason
import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.save
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.VoiceSettings
import java.nio.file.Files
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VoiceChecksTest {
    private val store = CredentialStore(Files.createTempDirectory("keys").toFile(), softwareCipher())
    private val net = Harness(credentials = store)
    private val settings = VoiceSettings(net.settings)
    private val background = Executor { kotlin.concurrent.thread { it.run() } }
    private val checks = VoiceChecks(
        settings,
        VoiceServices(settings, store, net.client, background, FakeScheduler()),
        net.client,
        background,
        { it.run() }
    )

    private val tests = LinkedBlockingQueue<List<VoiceStatus?>>()
    private val lists = LinkedBlockingQueue<ModelList>()

    private fun useServer(url: String) {
        settings.setAsrProvider(AsrProvider.OPENAI)
        settings.setAsrEndpoint("$url/v1/audio/transcriptions")
        store.save(SecretKeys.VoiceInputAsrTokenOpenai.KEY, "secret-token", url)
        net.settings.setString("voice_input.polish_endpoint", "$url/v1/chat/completions")
        store.save(SecretKeys.VoiceInputPolishTokenDeepseek.KEY, "secret-token", url)
    }

    private fun test(): VoiceStatus? {
        checks.testConfiguration { tests.add(listOf(it)) }
        return requireNotNull(tests.poll(5, TimeUnit.SECONDS)).single()
    }

    private fun list(): ModelList {
        checks.listPolishModels { lists.add(it) }
        return requireNotNull(lists.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun aWorkingServicePassesEvenWithVoiceInputSwitchedOff() {
        FakeServer { it.respond(200, """{"text":""}""") }.use { server ->
            useServer(server.url)

            assertNull(test())
            assertEquals(1, server.requests.size)
        }
    }

    @Test
    fun aRejectedTestGivesTheReasonAndNeverTheServersWords() {
        FakeServer { it.respond(401, """{"error":{"code":"invalid_api_key","message":"secret-token"}}""") }
            .use { server ->
                useServer(server.url)

                assertEquals(VoiceStatus.Rejected(FailureReason.KEY, 401, "invalid_api_key"), test())
                assertTrue(net.log.none { "secret-token" in it })
            }
    }

    @Test
    fun withoutAKeyTheTestSaysSo() {
        settings.setAsrProvider(AsrProvider.OPENAI)

        assertEquals(VoiceStatus.Problem(VoiceProblem.TOKEN_MISSING), test())
    }

    @Test
    fun aCancelledTestReportsNothing() {
        FakeServer { it.clientCloses(5_000) }.use { server ->
            useServer(server.url)
            val pending = checks.testConfiguration { tests.add(listOf(it)) }
            assertTrue(server.awaitRequests(1))

            pending.cancel()

            assertNull(tests.poll(500, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun theModelsOfThePolishServiceAreListedAndOneCanBeChosen() {
        FakeServer { it.respond(200, """{"data":[{"id":"m2"},{"id":"m1"}]}""") }.use { server ->
            useServer(server.url)

            assertEquals(ModelList.Names(listOf("m1", "m2")), list())
            checks.choosePolishModel("m2")
            assertEquals("m2", settings.polishModel)
        }
    }

    @Test
    fun aFailedModelQueryGivesTheSameKindOfReason() {
        FakeServer { it.respond(429, "secret-token") }.use { server ->
            useServer(server.url)

            assertEquals(ModelList.Failed(VoiceStatus.Rejected(FailureReason.QUOTA, 429, "")), list())
        }
    }
}
