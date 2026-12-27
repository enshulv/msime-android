package app.msime.android.net

import java.io.InterruptedIOException
import java.util.concurrent.atomic.AtomicBoolean
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import okio.utf8Size

interface NetSocketListener {
    fun message(bytes: ByteArray)

    fun text(message: String)

    fun closed()

    fun failed(result: NetResult)
}

interface NetSocket {
    fun send(bytes: ByteArray)

    fun close()
}

internal class LiveSocket(
    private val cancellation: Cancellation,
    private val listener: NetSocketListener,
    private val post: (() -> Unit) -> Unit,
    private val refusal: () -> NetRefusal?,
    private val record: (NetResult.Failure?) -> Unit,
    private val finished: () -> Unit,
    private val frameLimit: Long,
    private val streamLimit: Long
) : WebSocketListener(),
    NetSocket {
    private val lock = Any()
    private var socket: WebSocket? = null
    private val waiting = ArrayList<ByteString>()
    private var waitingBytes = 0L

    @Volatile
    private var opened = false

    @Volatile
    var abandoned = false
        private set
    private val done = AtomicBoolean()
    private val recorded = AtomicBoolean()
    private var received = 0L

    init {
        cancellation.onCancel {
            done.set(true)
            drop()
            finished()
        }
    }

    fun attach(webSocket: WebSocket) {
        val unwanted = synchronized(lock) {
            socket = webSocket
            if (!abandoned) {
                waiting.forEach { webSocket.send(it) }
                waiting.clear()
            }
            abandoned
        }
        if (unwanted) webSocket.cancel()
    }

    fun refuse(reason: NetRefusal) {
        drop()
        post { end { listener.failed(NetResult.Refused(reason)) } }
    }

    fun fail(kind: FailureKind) {
        val failure = NetResult.Failure(kind)
        report(failure)
        drop()
        post { end { listener.failed(failure) } }
    }

    override fun send(bytes: ByteArray) {
        if (done.get() || abandoned) return
        val reason = refusal()
        if (reason != null) {
            refuse(reason)
            return
        }
        val frame = bytes.toByteString()
        val overflow = synchronized(lock) {
            val live = socket
            when {
                abandoned -> false

                (live?.queueSize() ?: waitingBytes) + frame.size > OUTBOUND_LIMIT -> true

                live != null -> {
                    live.send(frame)
                    false
                }

                else -> {
                    waiting.add(frame)
                    waitingBytes += frame.size
                    false
                }
            }
        }
        if (overflow) fail(FailureKind.TOO_LARGE)
    }

    override fun close() {
        if (!done.compareAndSet(false, true)) return
        val live = synchronized(lock) {
            abandoned = true
            waiting.clear()
            socket
        }
        if (live != null && (!opened || !live.close(NORMAL, null))) live.cancel()
        finished()
    }

    override fun onOpen(webSocket: WebSocket, response: Response) {
        opened = true
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        val content = bytes.toByteArray()
        incoming(content.size.toLong()) { listener.message(content) }
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        incoming(text.utf8Size()) { listener.text(text) }
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.close(NORMAL, null)
        val failure =
            if (code == NORMAL || code == NO_STATUS) null else NetResult.Failure(FailureKind.UNREACHABLE)
        report(failure)
        deliver { end { if (failure == null) listener.closed() else listener.failed(failure) } }
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        if (done.get() || abandoned) return
        val failure = when {
            response != null && response.code != SWITCHED ->
                NetResult.Failure(FailureKind.REJECTED, response.code)

            t is InterruptedIOException -> NetResult.Failure(FailureKind.TIMEOUT)

            else -> NetResult.Failure(FailureKind.UNREACHABLE)
        }
        report(failure)
        deliver { end { listener.failed(failure) } }
    }

    private fun incoming(size: Long, event: () -> Unit) {
        if (abandoned) return
        received += size
        if (size > frameLimit || received > streamLimit) {
            fail(FailureKind.TOO_LARGE)
        } else {
            deliver(event)
        }
    }

    private fun report(failure: NetResult.Failure?) {
        if (recorded.compareAndSet(false, true)) record(failure)
    }

    private fun drop() {
        val live = synchronized(lock) {
            abandoned = true
            waiting.clear()
            socket
        }
        live?.cancel()
    }

    private fun deliver(event: () -> Unit) {
        post {
            if (!done.get() && !cancellation.cancelled) {
                val reason = refusal()
                if (reason == null) {
                    event()
                } else {
                    drop()
                    end { listener.failed(NetResult.Refused(reason)) }
                }
            }
        }
    }

    private fun end(event: () -> Unit) {
        if (cancellation.cancelled || !done.compareAndSet(false, true)) return
        finished()
        event()
    }

    private companion object {
        const val NORMAL = 1000
        const val NO_STATUS = 1005
        const val SWITCHED = 101
        const val OUTBOUND_LIMIT = 16L shl 20
    }
}
