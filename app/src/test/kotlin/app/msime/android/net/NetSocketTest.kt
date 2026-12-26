package app.msime.android.net

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.SecretCipher
import app.msime.android.credentials.softwareCipher
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetSocketTest {
    private val net = Harness()

    private class Events : NetSocketListener {
        val queue = LinkedBlockingQueue<Any>()

        override fun message(bytes: ByteArray) {
            queue.add(bytes)
        }

        override fun text(message: String) {
            queue.add("text:$message")
        }

        override fun closed() {
            queue.add("closed")
        }

        override fun failed(result: NetResult) {
            queue.add(result)
        }

        fun next(): Any = requireNotNull(queue.poll(5, TimeUnit.SECONDS)) { "no socket event" }
    }

    private val events = Events()

    private fun open(server: FakeSocketServer, headers: List<Pair<String, String>> = emptyList()) = net.client.open(
        request(server.url.replaceFirst("ws://", "http://"), NetFeature.VOICE, headers = headers),
        events
    )

    @Test
    fun messagesSentAtOnceArriveInOrderAndAnswersComeBack() {
        FakeSocketServer { peer, bytes -> peer.send(bytes) }.use { server ->
            val socket = open(server, listOf("X-Api-Key" to "k"))
            socket.send(byteArrayOf(1))
            socket.send(byteArrayOf(2))
            assertArrayEquals(byteArrayOf(1), events.next() as ByteArray)
            assertArrayEquals(byteArrayOf(2), events.next() as ByteArray)
            assertEquals("k", server.handshakes.peek()?.get("x-api-key"))
            socket.close()
            assertNotNull(server.closed.poll(5, TimeUnit.SECONDS))
            assertNull(events.queue.poll(200, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun theServerClosingIsReportedOnce() {
        FakeSocketServer { peer, _ -> peer.close() }.use { server ->
            open(server).send(byteArrayOf(1))
            assertEquals("closed", events.next())
            assertNull(events.queue.poll(300, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun aDroppedConnectionIsAFailure() {
        FakeSocketServer { peer, _ -> peer.drop() }.use { server ->
            open(server).send(byteArrayOf(1))
            assertEquals(FailureKind.UNREACHABLE, (events.next() as NetResult.Failure).kind)
        }
    }

    @Test
    fun aRefusedHandshakeCarriesTheStatus() {
        FakeSocketServer(status = 403).use { server ->
            open(server)
            val failure = events.next() as NetResult.Failure
            assertEquals(FailureKind.REJECTED, failure.kind)
            assertEquals(403, failure.status)
        }
    }

    @Test
    fun theGateStopsTheConnectionBeforeItIsMade() {
        net.refusal = NetRefusal.SENSITIVE_INPUT
        FakeSocketServer().use { server ->
            open(server)
            assertEquals(NetRefusal.SENSITIVE_INPUT, (events.next() as NetResult.Refused).reason)
            assertNull(server.handshakes.poll(200, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun aGateThatClosesLaterWithholdsTheAnswer() {
        net.direct = false
        FakeSocketServer { peer, bytes -> peer.send(bytes) }.use { server ->
            open(server).send(byteArrayOf(1))
            val delivery = net.awaitPending()
            net.refusal = NetRefusal.SENSITIVE_INPUT
            delivery.run()
            assertTrue(events.next() is NetResult.Refused)
            assertNotNull(server.closed.poll(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun cancellingInputDropsTheConnectionSilently() {
        FakeSocketServer().use { server ->
            open(server).send(byteArrayOf(1))
            server.nextMessage()
            net.client.cancelInput()
            assertNotNull(server.closed.poll(5, TimeUnit.SECONDS))
            assertNull(events.queue.poll(300, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun theLogNamesOnlyTheHost() {
        FakeSocketServer { peer, _ -> peer.close() }.use { server ->
            open(server, listOf("X-Api-Key" to "secret-token")).send("words".toByteArray())
            events.next()
            assertTrue(net.log.isNotEmpty())
            assertTrue(net.log.none { "secret-token" in it || "words" in it || "/api" in it })
        }
    }

    private class GatedCipher(private val inner: SecretCipher) : SecretCipher by inner {
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)

        override fun open(sealed: ByteArray, context: ByteArray): ByteArray {
            reading.countDown()
            release.await(10, TimeUnit.SECONDS)
            return inner.open(sealed, context)
        }
    }

    private val bearer = SecretUse(listOf("voice.token")) { (value) ->
        value?.let { Attachment(headers = listOf("Authorization" to it)) }
    }

    private fun keyed(cipher: SecretCipher, address: String): Harness {
        val store = CredentialStore(Files.createTempDirectory("gated").toFile(), cipher)
        assertTrue(store.save("voice.token", "secret-1234", address))
        return Harness(credentials = store)
    }

    private fun address(server: FakeSocketServer) = server.url.replaceFirst("ws://", "http://")

    private fun openKeyed(harness: Harness, server: FakeSocketServer, to: Events = events) = harness.client.open(
        request(address(server), NetFeature.VOICE, secrets = bearer),
        to
    )

    @Test
    fun openReturnsWhileTheKeyIsStillBeingReadAndKeepsWhatWasSent() {
        val cipher = GatedCipher(softwareCipher())
        FakeSocketServer().use { server ->
            val harness = keyed(cipher, address(server))
            val started = System.nanoTime()
            val socket = openKeyed(harness, server)
            socket.send(byteArrayOf(1))
            socket.send(byteArrayOf(2))
            assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started) < 5)
            assertTrue(cipher.reading.await(5, TimeUnit.SECONDS))
            assertNull(server.handshakes.poll())
            cipher.release.countDown()
            assertArrayEquals(byteArrayOf(1), server.nextMessage())
            assertArrayEquals(byteArrayOf(2), server.nextMessage())
        }
    }

    @Test
    fun cancellingBeforeTheConnectionIsMadeNeverConnects() {
        val cancels = listOf<(Harness, NetSocket) -> Unit>(
            { _, socket -> socket.close() },
            { harness, _ -> harness.client.cancelInput() },
            { harness, _ -> harness.client.cancelAll() }
        )
        for (cancel in cancels) {
            val cipher = GatedCipher(softwareCipher())
            FakeSocketServer().use { server ->
                val harness = keyed(cipher, address(server))
                val socket = openKeyed(harness, server)
                assertTrue(cipher.reading.await(5, TimeUnit.SECONDS))
                cancel(harness, socket)
                cipher.release.countDown()
                assertNull(server.handshakes.poll(500, TimeUnit.MILLISECONDS))
                assertNull(events.queue.poll(100, TimeUnit.MILLISECONDS))
            }
        }
    }

    @Test
    fun nothingIsReportedAfterCancelAllWhicheverWayOpeningFailed() {
        FakeSocketServer().use { server ->
            val refused = keyed(softwareCipher(), address(server)).also { it.refusal = NetRefusal.SWITCHED_OFF }
            val elsewhere = keyed(softwareCipher(), "https://elsewhere.example")
            val unkeyed = Harness()
            for (harness in listOf(refused, elsewhere, unkeyed)) {
                harness.direct = false
                openKeyed(harness, server)
                val delivery = harness.awaitPending()
                harness.client.cancelAll()
                delivery.run()
                assertNull(events.queue.poll(100, TimeUnit.MILLISECONDS))
            }
            assertNull(server.handshakes.poll(100, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun moreWaitingToBeSentThanTheQueueHoldsFailsTheConnection() {
        val cipher = GatedCipher(softwareCipher())
        FakeSocketServer().use { server ->
            val harness = keyed(cipher, address(server))
            val socket = openKeyed(harness, server)
            assertTrue(cipher.reading.await(5, TimeUnit.SECONDS))
            socket.send(ByteArray(8 shl 20))
            socket.send(ByteArray(8 shl 20))
            assertNull(events.queue.poll(100, TimeUnit.MILLISECONDS))
            socket.send(byteArrayOf(1))
            assertEquals(FailureKind.TOO_LARGE, (events.next() as NetResult.Failure).kind)
            cipher.release.countDown()
            assertNull(server.handshakes.poll(500, TimeUnit.MILLISECONDS))
        }
    }

    private fun openLimited(server: FakeSocketServer, frame: Long, stream: Long = NetRequest.STREAM_LIMIT) =
        net.client.open(
            NetRequest(
                NetFeature.VOICE,
                "test",
                requireNotNull(Endpoint.userSupplied(address(server))),
                quick,
                responseLimit = frame,
                streamLimit = stream
            ),
            events
        )

    @Test
    fun aFrameOverTheLimitFailsTheConnection() {
        FakeSocketServer { peer, _ ->
            peer.send(ByteArray(100))
            peer.send(ByteArray(101))
        }.use { server ->
            openLimited(server, frame = 100).send(byteArrayOf(1))
            assertEquals(100, (events.next() as ByteArray).size)
            assertEquals(FailureKind.TOO_LARGE, (events.next() as NetResult.Failure).kind)
            assertNotNull(server.closed.poll(5, TimeUnit.SECONDS))
            assertNull(events.queue.poll(300, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun framesAddingUpOverTheTotalFailTheConnection() {
        FakeSocketServer { peer, _ -> repeat(3) { peer.send(ByteArray(40)) } }.use { server ->
            openLimited(server, frame = 100, stream = 100).send(byteArrayOf(1))
            assertEquals(40, (events.next() as ByteArray).size)
            assertEquals(40, (events.next() as ByteArray).size)
            assertEquals(FailureKind.TOO_LARGE, (events.next() as NetResult.Failure).kind)
        }
    }

    @Test
    fun aTextFrameReachesTheCallerAndCountsAgainstTheLimit() {
        FakeSocketServer { peer, _ ->
            peer.text("好")
            peer.text("超过")
        }.use { server ->
            openLimited(server, frame = 3).send(byteArrayOf(1))
            assertEquals("text:好", events.next())
            assertEquals(FailureKind.TOO_LARGE, (events.next() as NetResult.Failure).kind)
        }
    }

    private fun heartbeat(server: FakeSocketServer) = net.client.open(
        request(
            address(server),
            NetFeature.VOICE,
            timeouts = NetTimeouts(5_000, null, null, heartbeatMillis = 200)
        ),
        events
    )

    @Test
    fun aPeerThatStopsAnsweringIsNoticed() {
        FakeSocketServer(answersPings = false).use { server ->
            heartbeat(server)
            assertEquals(FailureKind.TIMEOUT, (events.next() as NetResult.Failure).kind)
        }
    }

    @Test
    fun aQuietPeerThatAnswersPingsStaysConnected() {
        FakeSocketServer().use { server ->
            val socket = heartbeat(server)
            assertNull(events.queue.poll(1_000, TimeUnit.MILLISECONDS))
            socket.send(byteArrayOf(7))
            assertArrayEquals(byteArrayOf(7), server.nextMessage())
        }
    }

    @Test
    fun aPeerThatNeverAnswersTheHandshakeTimesOut() {
        ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).use { silent ->
            net.client.open(
                request(
                    "http://127.0.0.1:${silent.localPort}/api",
                    NetFeature.VOICE,
                    timeouts = NetTimeouts(300, null, null)
                ),
                events
            )
            assertEquals(FailureKind.TIMEOUT, (events.next() as NetResult.Failure).kind)
        }
    }

    @Test
    fun anAbnormalCloseCodeIsAFailure() {
        FakeSocketServer { peer, _ -> peer.close(1008) }.use { server ->
            open(server).send(byteArrayOf(1))
            assertEquals(FailureKind.UNREACHABLE, (events.next() as NetResult.Failure).kind)
            assertNull(events.queue.poll(300, TimeUnit.MILLISECONDS))
            assertTrue(net.log.toString(), net.log.single().contains("unreachable"))
        }
    }

    @Test
    fun aGateThatClosesStopsWhatWouldBeSent() {
        FakeSocketServer().use { server ->
            val socket = open(server)
            socket.send(byteArrayOf(1))
            server.nextMessage()
            net.refusal = NetRefusal.SENSITIVE_INPUT
            socket.send(byteArrayOf(2))
            assertEquals(NetRefusal.SENSITIVE_INPUT, (events.next() as NetResult.Refused).reason)
            assertNotNull(server.closed.poll(5, TimeUnit.SECONDS))
            assertNull(server.messages.poll(200, TimeUnit.MILLISECONDS))
        }
    }

    @Test
    fun compressionIsNeitherOfferedNorAccepted() {
        FakeSocketServer(upgradeHeaders = "Sec-WebSocket-Extensions: permessage-deflate\r\n") { peer, _ ->
            peer.compressed(byteArrayOf(0x03, 0x00))
        }.use { server ->
            open(server).send(byteArrayOf(1))
            assertEquals(FailureKind.UNREACHABLE, (events.next() as NetResult.Failure).kind)
            assertNull(server.handshakes.peek()?.get("sec-websocket-extensions"))
        }
    }
}
