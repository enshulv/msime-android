package app.msime.android.net

import app.msime.android.settings.SettingsStore
import app.msime.android.testing.FakeContext
import java.security.KeyStore
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue

class Harness(userCertificates: () -> KeyStore = { error("unused") }) {
    val settings = SettingsStore(FakeContext())
    val log = CopyOnWriteArrayList<String>()
    var refusal: NetRefusal? = null
    private val pending = LinkedBlockingQueue<Runnable>()
    var direct = true
    val client = NetClient(
        settings = settings,
        gate = { _, _ -> refusal },
        deliver = Executor { if (direct) it.run() else pending.add(it) },
        log = { log.add(it) },
        userCertificates = userCertificates
    )

    fun awaitPending(): Runnable = requireNotNull(pending.poll(5, TimeUnit.SECONDS))

    fun sendAndWait(request: NetRequest): NetResult {
        val results = LinkedBlockingQueue<NetResult>()
        client.send(request) { results.add(it) }
        val result = results.poll(30, TimeUnit.SECONDS)
        assertTrue("no callback", result != null)
        return result!!
    }
}

val quick = NetTimeouts(connectMillis = 20_000, idleMillis = 20_000, totalMillis = 30_000)

fun request(
    url: String,
    feature: NetFeature = NetFeature.CLOUD,
    method: String = "GET",
    headers: List<Pair<String, String>> = emptyList(),
    body: NetBody? = null,
    timeouts: NetTimeouts = quick,
    responseLimit: Long = NetRequest.DEFAULT_LIMIT,
    retryDelaysMillis: List<Long> = emptyList(),
    saveTo: java.io.File? = null,
    connectionTest: Boolean = false
) = NetRequest(
    feature = feature,
    provider = "test",
    endpoint = requireNotNull(Endpoint.userSupplied(url)),
    timeouts = timeouts,
    method = method,
    headers = headers,
    body = body,
    responseLimit = responseLimit,
    retryDelaysMillis = retryDelaysMillis,
    saveTo = saveTo,
    connectionTest = connectionTest
)

fun NetResult.success(): NetResult.Success = this as? NetResult.Success ?: error("expected success, got $this")

fun NetResult.failure(): NetResult.Failure = this as? NetResult.Failure ?: error("expected failure, got $this")
