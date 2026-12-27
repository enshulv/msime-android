package app.msime.android.resources

import app.msime.android.net.Cancellation
import app.msime.android.net.FakeServer
import app.msime.android.net.Harness
import app.msime.android.net.NetRequest
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NetResourceFetcherTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val harness = Harness()
    private val fetcher = netResourceFetcher(harness.client)

    @Test
    fun redirectsAreFollowedAndProgressIsReported() {
        FakeServer {
            if (it.request.target == "/file") {
                it.respond(302, "", listOf("Location: /real"))
            } else {
                it.respond(200, "payload")
            }
        }.use { server ->
            val target = File(folder.root, "out")
            var seen = 0L

            val result = fetcher.fetch("${server.url}/file", target, Cancellation()) { seen = it }

            assertEquals(FetchResult.DONE, result)
            assertEquals("payload", target.readText())
            assertEquals(7L, seen)
        }
    }

    @Test
    fun aRefusedStatusEndlessRedirectOrPlainAddressFails() {
        FakeServer { it.respond(404, "no") }.use { server ->
            assertEquals(FetchResult.FAILED, fetcher.fetch(server.url, File(folder.root, "a"), Cancellation()) {})
        }
        FakeServer { it.respond(302, "", listOf("Location: /again")) }.use { server ->
            assertEquals(FetchResult.FAILED, fetcher.fetch(server.url, File(folder.root, "b"), Cancellation()) {})
        }
        assertEquals(
            FetchResult.FAILED,
            fetcher.fetch("http://models.example/x", File(folder.root, "c"), Cancellation()) {}
        )
    }

    @Test
    fun aBodyOverTheDownloadLimitIsReportedAsTooLarge() {
        FakeServer { it.head(200, listOf("Content-Length: ${NetRequest.DOWNLOAD_LIMIT + 1}")) }.use { server ->
            val target = File(folder.root, "big")

            assertEquals(FetchResult.TOO_LARGE, fetcher.fetch(server.url, target, Cancellation()) {})
            assertEquals(emptyList<String>(), folder.root.list()?.toList())
        }
    }

    @Test
    fun aCancelledFetchSaysSo() {
        val cancellation = Cancellation()
        cancellation.cancel()

        val result = fetcher.fetch("http://127.0.0.1:1/x", File(folder.root, "d"), cancellation) {}

        assertEquals(FetchResult.CANCELLED, result)
    }
}
