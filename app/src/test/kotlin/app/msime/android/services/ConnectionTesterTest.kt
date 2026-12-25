package app.msime.android.services

import app.msime.android.net.Endpoint
import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRefusal
import app.msime.android.net.request
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectionTesterTest {
    private val harness = Harness()
    private val tester = ConnectionTester(harness.client)
    private val outcomes = LinkedBlockingQueue<ConnectionOutcome>()

    private fun testRequest(url: String) =
        connectionTestRequest(NetFeature.AI, "test", requireNotNull(Endpoint.userSupplied(url)))

    private fun outcome(url: String, check: (String) -> ConnectionFailure? = { null }): ConnectionOutcome {
        tester.test(testRequest(url), { check(String(it.body)) }) { outcomes.add(it) }
        return requireNotNull(outcomes.poll(5, TimeUnit.SECONDS))
    }

    @Test
    fun aGoodReplyPassesAndTheServiceCanStillRejectItsContent() {
        FakeServer { it.respond(200, "ok") }.use { server ->
            assertEquals(ConnectionOutcome.Passed, outcome(server.url))
            val failed = outcome(server.url) { ConnectionFailure.NO_CONTENT } as ConnectionOutcome.Failed
            assertEquals(ConnectionFailure.NO_CONTENT, failed.failure)
            assertEquals(200, failed.status)
        }
    }

    @Test
    fun aRefusalByTheServerCarriesStatusAndItsExplanation() {
        FakeServer { it.respond(401, "bad key") }.use { server ->
            val failed = outcome(server.url) as ConnectionOutcome.Failed
            assertEquals(ConnectionFailure.REJECTED, failed.failure)
            assertEquals(401, failed.status)
            assertEquals("bad key", failed.detail)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun anOrdinaryRequestIsNotAcceptedAsATest() {
        tester.test(request("http://127.0.0.1:1")) { outcomes.add(it) }
    }

    @Test
    fun theSettingsPageClientSendsNothingButConnectionTests() {
        for (feature in NetFeature.entries) {
            assertNull(connectionTestsOnly.refusal(feature, true))
            assertEquals(NetRefusal.SWITCHED_OFF, connectionTestsOnly.refusal(feature, false))
        }
    }
}
