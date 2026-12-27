package app.msime.android.net

import java.io.File
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetClientTest {
    private val harness = Harness()

    @Test
    fun successCarriesStatusHeadersAndBody() {
        FakeServer { it.respond(201, "你好", listOf("X-Thing: 1")) }.use { server ->
            val result = harness.sendAndWait(
                request(
                    "${server.url}/a?b=c",
                    method = "POST",
                    headers = listOf("Authorization" to "Bearer k"),
                    body = NetBody.Bytes("payload".toByteArray(), "application/json")
                )
            ).success()
            assertEquals(201, result.status)
            assertEquals("1", result.headers["x-thing"])
            assertEquals("你好", String(result.body))
            val seen = server.requests.single()
            assertEquals("POST", seen.method)
            assertEquals("/a?b=c", seen.target)
            assertEquals("Bearer k", seen.headers["authorization"])
            assertEquals("application/json", seen.headers["content-type"])
            assertEquals("payload", String(seen.body))
        }
    }

    @Test
    fun anyMethodIsSentAsGiven() {
        FakeServer { it.respond(207, "<x/>") }.use { server ->
            for (method in listOf("PROPFIND", "MKCOL", "DELETE", "PUT", "POST")) {
                assertEquals(207, harness.client.execute(request(server.url, method = method)).success().status)
            }
            assertEquals(listOf("PROPFIND", "MKCOL", "DELETE", "PUT", "POST"), server.requests.map { it.method })
        }
    }

    @Test
    fun nonSuccessStatusIsRejectedWithoutKeepingTheBody() {
        FakeServer { it.respond(401, "错".repeat(200), listOf("x-amz-bucket-region: eu")) }.use { server ->
            val failure = harness.sendAndWait(request(server.url)).failure()
            assertEquals(FailureKind.REJECTED, failure.kind)
            assertEquals(401, failure.status)
            assertEquals("eu", failure.headers["x-amz-bucket-region"])
            assertNull(failure.code)
            assertFalse(failure.toString().contains("错"))
        }
    }

    @Test
    fun redirectsAreNotFollowedSoCredentialsStayOnTheNamedHost() {
        FakeServer { it.respond(200, "stolen") }.use { other ->
            FakeServer { it.respond(307, "", listOf("Location: ${other.url.replace("127.0.0.1", "localhost")}/x")) }
                .use { server ->
                    val failure = harness.sendAndWait(
                        request(server.url, headers = listOf("Authorization" to "Bearer k"))
                    ).failure()
                    assertEquals(FailureKind.REJECTED, failure.kind)
                    assertEquals(307, failure.status)
                    assertEquals(0, other.connections.get())
                }
        }
    }

    @Test
    fun refusedConnectionAndUnknownHostAreUnreachable() {
        val port = ServerSocket(0).use { it.localPort }
        assertEquals(FailureKind.UNREACHABLE, harness.sendAndWait(request("http://127.0.0.1:$port")).failure().kind)
        assertEquals(
            FailureKind.UNREACHABLE,
            harness.sendAndWait(request("http://no-such-host.invalid/")).failure().kind
        )
    }

    @Test
    fun aPeerThatHangsUpHalfwayIsUnreachableWhateverTheStatusWas() {
        for (status in listOf(200, 500)) {
            FakeServer {
                it.head(status, listOf("Content-Length: 100"))
                it.write("half")
            }.use { server ->
                val failure = harness.sendAndWait(request(server.url)).failure()
                assertEquals(FailureKind.UNREACHABLE, failure.kind)
            }
        }
        FakeServer {}.use { server ->
            assertEquals(FailureKind.UNREACHABLE, harness.sendAndWait(request(server.url)).failure().kind)
        }
    }

    @Test
    fun silenceHitsTheIdleTimeout() {
        FakeServer { it.clientCloses(3_000) }.use { server ->
            val timeouts = NetTimeouts(connectMillis = 2_000, idleMillis = 200, totalMillis = null)
            val failure = harness.sendAndWait(request(server.url, timeouts = timeouts)).failure()
            assertEquals(FailureKind.TIMEOUT, failure.kind)
        }
    }

    @Test
    fun aTrickleHitsTheTotalTimeLimit() {
        FakeServer {
            it.head(200, listOf("Content-Length: 1000"))
            repeat(100) { _ ->
                it.write("x")
                Thread.sleep(50)
            }
        }.use { server ->
            val timeouts = NetTimeouts(connectMillis = 2_000, idleMillis = null, totalMillis = 400)
            val failure = harness.sendAndWait(request(server.url, timeouts = timeouts)).failure()
            assertEquals(FailureKind.TIMEOUT, failure.kind)
        }
    }

    @Test
    fun aBodyOverTheLimitIsTooLargeWhetherOrNotItIsDeclared() {
        FakeServer { it.respond(200, "x".repeat(11)) }.use { server ->
            assertEquals(
                FailureKind.TOO_LARGE,
                harness.sendAndWait(request(server.url, responseLimit = 10)).failure().kind
            )
            assertEquals(11, harness.sendAndWait(request(server.url, responseLimit = 11)).success().body.size)
        }
        FakeServer {
            it.head(200, listOf("Transfer-Encoding: chunked"))
            repeat(8) { _ -> it.write("4\r\nxxxx\r\n") }
            it.write("0\r\n\r\n")
        }.use { server ->
            assertEquals(
                FailureKind.TOO_LARGE,
                harness.sendAndWait(request(server.url, responseLimit = 10)).failure().kind
            )
        }
    }

    @Test
    fun theStandardLimitsAndTimeoutsAreTheSpecifiedOnes() {
        assertEquals(1L shl 20, NetRequest.DEFAULT_LIMIT)
        assertEquals(16L shl 20, NetRequest.MODEL_LIST_LIMIT)
        assertEquals(256L shl 10, NetRequest.TEST_LIMIT)
        assertEquals(512L shl 20, NetRequest.DOWNLOAD_LIMIT)
        assertEquals(64L shl 20, NetRequest.STREAM_LIMIT)
        assertEquals(10_000L, NetTimeouts.HEARTBEAT_MILLIS)
        fun values(t: NetTimeouts) = listOf(t.connectMillis, t.idleMillis, t.totalMillis)
        assertEquals(listOf(2_000L, 2_000L, null), values(NetTimeouts.CLOUD))
        assertEquals(listOf(2_500L, null, 8_000L), values(NetTimeouts.AI))
        assertEquals(listOf(2_500L, null, 30_000L), values(NetTimeouts.AI_REASONING))
        assertEquals(listOf(1_500L, null, 2_500L), values(NetTimeouts.AI_SELECTOR))
        assertEquals(listOf(5_000L, null, 15_000L), values(NetTimeouts.TEST))
        assertEquals(listOf(15_000L, 60_000L, null), values(NetTimeouts.SYNC_TRANSFER))
        assertEquals(listOf(15_000L, 60_000L, 120_000L), values(NetTimeouts.SYNC_LIST))
        assertEquals(listOf(15_000L, 60_000L, 60_000L), values(NetTimeouts.SYNC_DELETE))
        assertEquals(60_000L, NetTimeouts.SYNC_TRANSFER.stall?.windowMillis)
        assertEquals(60L * 1024, NetTimeouts.SYNC_TRANSFER.stall?.minimumBytes)
        assertEquals(listOf(200L, 800L), NetRequest.SYNC_RETRY_DELAYS)
    }

    @Test
    fun cancellingDropsTheConnectionAndNeverCallsBack() {
        val dropped = CountDownLatch(1)
        FakeServer { if (it.clientCloses(4_000)) dropped.countDown() }.use { server ->
            val results = LinkedBlockingQueue<NetResult>()
            val call = harness.client.send(request(server.url)) { results.add(it) }
            assertTrue(server.awaitRequests(1))
            call.cancel()
            assertTrue(dropped.await(2, TimeUnit.SECONDS))
            assertNull(results.poll(300, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun cancellingAfterTheResponseArrivedButBeforeDeliveryStillSilences() {
        FakeServer { it.respond(200) }.use { server ->
            harness.direct = false
            var called = false
            val call = harness.client.send(request(server.url)) { called = true }
            val delivery = harness.awaitPending()
            call.cancel()
            delivery.run()
            assertFalse(called)
        }
    }

    @Test
    fun aCancelledBlockingCallReturnsCancelledAndAPreCancelledOneNeverConnects() {
        FakeServer { it.clientCloses(4_000) }.use { server ->
            val cancellation = Cancellation().apply { cancel() }
            assertEquals(NetResult.Cancelled, harness.client.execute(request(server.url), cancellation))
            assertEquals(0, server.connections.get())
            val later = Cancellation()
            val results = LinkedBlockingQueue<NetResult>()
            Thread { results.add(harness.client.execute(request(server.url), later)) }.start()
            assertTrue(server.awaitRequests(1))
            later.cancel()
            assertEquals(NetResult.Cancelled, results.poll(2, TimeUnit.SECONDS))
        }
    }

    @Test
    fun cancelInputEndsOnlyRequestsThatBelongToAnInputField() {
        val release = CountDownLatch(1)
        FakeServer {
            release.await(4, TimeUnit.SECONDS)
            it.respond(200)
        }.use { server ->
            val results = LinkedBlockingQueue<NetFeature>()
            for (feature in NetFeature.entries) {
                harness.client.send(request("${server.url}/$feature", feature = feature)) { results.add(feature) }
            }
            assertTrue(server.awaitRequests(NetFeature.entries.size))
            harness.client.cancelInput()
            release.countDown()
            val kept = setOf(NetFeature.SYNC, NetFeature.COMMUNITY, NetFeature.UPDATE, NetFeature.DOWNLOAD)
            val delivered = List(kept.size) { results.poll(2, TimeUnit.SECONDS) }
            assertEquals(kept, delivered.toSet())
            assertNull(results.poll(300, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun cancelAllEndsEverything() {
        val dropped = CountDownLatch(2)
        FakeServer { if (it.clientCloses(4_000)) dropped.countDown() }.use { server ->
            val results = LinkedBlockingQueue<NetResult>()
            harness.client.send(request(server.url, feature = NetFeature.SYNC)) { results.add(it) }
            harness.client.send(request(server.url)) { results.add(it) }
            assertTrue(server.awaitRequests(2))
            harness.client.cancelAll()
            assertTrue(dropped.await(2, TimeUnit.SECONDS))
            assertNull(results.poll(300, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun aParserDecidesBetweenNotJsonAndNoContent() {
        val success = NetResult.Success(200, emptyMap(), "abc".toByteArray())
        assertEquals("abc", (success.decode { it } as Decoded.Value).value)
        assertEquals(
            FailureKind.NOT_JSON,
            (success.decode<String> { throw IllegalStateException(it) } as Decoded.Failed).kind
        )
        assertEquals(FailureKind.NO_CONTENT, (success.decode<String> { null } as Decoded.Failed).kind)
    }

    @Test
    fun builtInAddressesMustBeHttpsAndUserAddressesMayBeHttp() {
        assertNull(Endpoint.builtIn("http://example.com/"))
        assertEquals("example.com", Endpoint.builtIn("https://example.com/x")?.host)
        assertEquals("127.0.0.1", Endpoint.builtIn("http://127.0.0.1:8/x")?.host)
        assertEquals("lan.box", Endpoint.userSupplied("http://lan.box:11434/v1")?.host)
        assertEquals("https://api.example.com/v1", Endpoint.userSupplied(" api.example.com/v1 ")?.address)
        assertEquals("https://host.example:8443/", Endpoint.userSupplied("host.example:8443")?.address)
        assertNull(Endpoint.userSupplied("ftp://example.com/"))
        assertEquals("http://example.com/", Endpoint.userSupplied("ws://example.com/")?.address)
        assertEquals("https://example.com/", Endpoint.userSupplied("WSS://example.com/")?.address)
        assertNull(Endpoint.builtIn("ws://example.com/"))
        assertNull(Endpoint.userSupplied("  "))
        assertNull(Endpoint.userSupplied("http://"))
    }

    @Test
    fun anUnsendableHeaderFailsWithoutRepeatingItsValue() {
        FakeServer { it.respond(200) }.use { server ->
            val failure = harness.sendAndWait(
                request(server.url, headers = listOf("x-api-key" to "SECRET\nSECRET密"))
            ).failure()
            assertEquals(FailureKind.UNREACHABLE, failure.kind)
            assertNull(failure.code)
            assertEquals(0, server.connections.get())
            assertFalse(harness.log.joinToString().contains("SECRET"))
        }
    }

    private fun chunked(bytes: Int) = FakeServer {
        it.head(200, listOf("Transfer-Encoding: chunked"))
        it.write("${bytes.toString(16)}\r\n${"x".repeat(bytes)}\r\n0\r\n\r\n")
    }

    @Test
    fun aDownloadKeepsToTheRequestedLimitAndLeavesNothingBehind() {
        val directory = Files.createTempDirectory("download").toFile()
        val target = File(directory, "file").apply { writeText("old") }
        val servers = listOf(FakeServer { it.respond(200, "x".repeat(11)) }, chunked(11))
        for (server in servers) {
            server.use {
                val result = harness.sendAndWait(request(it.url, saveTo = target, responseLimit = 10))
                assertEquals(FailureKind.TOO_LARGE, result.failure().kind)
                assertEquals(listOf("file"), directory.list()?.toList())
                assertEquals("old", target.readText())
            }
        }
        chunked(11).use {
            harness.sendAndWait(request(it.url, saveTo = target, responseLimit = 11)).success()
            assertEquals("x".repeat(11), target.readText())
        }
    }

    @Test
    fun aDownloadWithoutALimitMayExceedTheReplyLimitButNotTheDownloadDefault() {
        val directory = Files.createTempDirectory("download").toFile()
        val target = File(directory, "file")
        val size = NetRequest.DEFAULT_LIMIT.toInt() + 1
        FakeServer { it.respond(200, ByteArray(size)) }.use { server ->
            val plain = NetRequest(
                NetFeature.DOWNLOAD,
                "test",
                requireNotNull(Endpoint.userSupplied(server.url)),
                quick,
                saveTo = target
            )
            harness.sendAndWait(plain).success()
            assertEquals(size.toLong(), target.length())
            target.delete()
        }
        FakeServer { it.head(200, listOf("Content-Length: ${NetRequest.DOWNLOAD_LIMIT + 1}")) }.use { server ->
            val plain = NetRequest(
                NetFeature.DOWNLOAD,
                "test",
                requireNotNull(Endpoint.userSupplied(server.url)),
                quick,
                saveTo = target
            )
            assertEquals(FailureKind.TOO_LARGE, harness.sendAndWait(plain).failure().kind)
            assertEquals(0, directory.list()?.size)
        }
    }
}
