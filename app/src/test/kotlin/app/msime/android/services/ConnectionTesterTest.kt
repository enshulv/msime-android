package app.msime.android.services

import app.msime.android.net.Endpoint
import app.msime.android.net.FailureReason
import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetTimeouts
import app.msime.android.net.request
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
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
    fun aTestRequestCarriesTheTestTimeLimitsAndBypassesTheSwitches() {
        val request = testRequest("http://127.0.0.1:1")
        assertSame(NetTimeouts.TEST, request.timeouts)
        assertEquals(NetRequest.TEST_LIMIT, request.responseLimit)
        assertTrue(request.connectionTest)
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
        FakeServer { it.respond(401, """{"error":{"code":"invalid_api_key"}}""") }.use { server ->
            val failed = outcome(server.url) as ConnectionOutcome.Failed
            assertEquals(ConnectionFailure.REJECTED, failed.failure)
            assertEquals(401, failed.status)
            assertEquals("invalid_api_key", failed.detail)
            assertEquals(FailureReason.KEY, failed.reason)
        }
    }

    @Test
    fun aKeyEchoedByTheServerReachesNeitherTheOutcomeNorTheLog() {
        val key = "sk-echo-marker-9Zq"
        val bodies = listOf(
            "Incorrect API key provided: $key",
            """{"error":{"message":"Incorrect API key provided: $key","code":"invalid_api_key"}}""",
            """{"error":{"code":"$key","type":"$key"},"code":"$key","message":"$key"}""",
            "<Error><Code>$key</Code><AWSAccessKeyId>$key</AWSAccessKeyId></Error>"
        )
        for (body in bodies) {
            FakeServer { it.respond(401, body, listOf("x-echo: $key")) }.use { server ->
                val failed = outcome(server.url) as ConnectionOutcome.Failed
                assertFalse(failed.detail, key in failed.detail)
            }
        }
        assertEquals(bodies.size, harness.log.size)
        assertTrue(harness.log.none { key in it })
    }

    @Test
    fun theReasonFollowsTheStatusAndTheKnownCode() {
        val cases = listOf(
            Triple(401, "", FailureReason.KEY),
            Triple(403, "<Error><Code>SignatureDoesNotMatch</Code></Error>", FailureReason.KEY),
            Triple(404, "nope", FailureReason.ADDRESS),
            Triple(403, "<s3:Error><s3:Code>NoSuchBucket</s3:Code></s3:Error>", FailureReason.ADDRESS),
            Triple(429, "", FailureReason.QUOTA),
            Triple(400, """{"error":{"type": "insufficient_quota"}}""", FailureReason.QUOTA),
            Triple(500, "boom", FailureReason.SERVER)
        )
        for ((status, body, reason) in cases) {
            FakeServer { it.respond(status, body) }.use { server ->
                assertEquals("$status $body", reason, (outcome(server.url) as ConnectionOutcome.Failed).reason)
            }
        }
    }

    @Test
    fun aCancelledTestReportsNothing() {
        FakeServer { it.clientCloses(3_000) }.use { server ->
            val pending = tester.test(testRequest(server.url)) { outcomes.add(it) }
            assertTrue(server.awaitRequests(1))
            pending.cancel()
            assertNull(outcomes.poll(300, TimeUnit.MILLISECONDS))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun anOrdinaryRequestIsNotAcceptedAsATest() {
        tester.test(request("http://127.0.0.1:1")) { outcomes.add(it) }
    }
}
