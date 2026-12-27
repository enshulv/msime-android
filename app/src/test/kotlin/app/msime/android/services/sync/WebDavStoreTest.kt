package app.msime.android.services.sync

import app.msime.android.net.FakeServer
import app.msime.android.net.NetTimeouts
import app.msime.android.net.Seen
import app.msime.android.net.save
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun multistatus(vararg entries: Pair<String, Long?>): String =
    "<?xml version=\"1.0\" encoding=\"utf-8\"?><x:multistatus xmlns:x=\"DAV:\">" +
        entries.joinToString("") { (href, size) ->
            val kind = if (size == null) "<x:collection/>" else ""
            val length = if (size == null) "" else "<x:getcontentlength>$size</x:getcontentlength>"
            "<x:response><x:href>$href</x:href><x:propstat><x:prop><x:resourcetype>$kind</x:resourcetype>" +
                "$length</x:prop></x:propstat></x:response>"
        } + "</x:multistatus>"

class WebDavStoreTest {
    private val sent = Sent()

    private fun store(
        url: String,
        user: String = "",
        password: String = "",
        root: String = "msime-android"
    ): WebDavStore {
        sent.vault.save("sync.webdav_password", password, url)
        return WebDavStore.create(url, user, root, sent::send)!!
    }

    private fun serve(reply: (Seen) -> Pair<Int, String>) = FakeServer { exchange ->
        val (status, body) = reply(exchange.request)
        exchange.respond(status, body)
    }

    private fun FakeServer.lines() = requests.map { "${it.method} ${it.target}" }

    @Test
    fun uploadCreatesEveryOwnedDirectoryBeforePuttingTheFile() {
        serve { if (it.method == "MKCOL") 201 to "" else 201 to "" }.use { server ->
            val source = scratch().write("snap", "hello")
            val result = store("${server.url}/dav/my%20files", "u", "p").upload("devices/ab/1-2.zip", source)
            assertTrue(result is Remote.Ok)
            assertEquals(
                listOf(
                    "MKCOL /dav/my%20files/msime-android/",
                    "MKCOL /dav/my%20files/msime-android/devices/",
                    "MKCOL /dav/my%20files/msime-android/devices/ab/",
                    "PUT /dav/my%20files/msime-android/devices/ab/1-2.zip"
                ),
                server.lines()
            )
            val put = server.requests.last()
            assertEquals("5", put.headers["content-length"])
            assertEquals("hello", String(put.body))
            val expected = "Basic " + Base64.getEncoder().encodeToString("u:p".toByteArray())
            assertTrue(server.requests.all { it.headers["authorization"] == expected })
        }
    }

    @Test
    fun aSnapshotLargerThanAListingMayBeDownloaded() {
        val size = LIST_LIMIT.toInt() + 1
        FakeServer { it.respond(200, ByteArray(size)) }.use { server ->
            val target = scratch().resolve("snap")
            assertTrue(store(server.url).download("devices/a.zip", target) is Remote.Ok)
            assertEquals(size.toLong(), target.length())
        }
    }

    @Test
    fun anExistingDirectoryIsNotAnError() {
        serve { if (it.method == "MKCOL") 405 to "" else 201 to "" }.use { server ->
            val result = store(server.url).upload("devices/a.json", scratch().write("f", "{}"))
            assertTrue(result is Remote.Ok)
        }
    }

    @Test
    fun aDirectoryThatCannotBeCreatedStopsTheUpload() {
        serve { if (it.method == "MKCOL") 403 to "no quota" else 201 to "" }.use { server ->
            val result = store(server.url).upload("devices/a.json", scratch().write("f", "{}")) as Remote.Failed
            assertEquals(403, result.status)
            assertEquals("", result.detail)
            assertEquals(listOf("MKCOL /msime-android/"), server.lines())
        }
    }

    @Test
    fun noCredentialMeansNoAuthorizationHeader() {
        serve { 204 to "" }.use { server ->
            assertTrue(store(server.url).delete("devices/a.json") is Remote.Ok)
            assertEquals(null, server.requests.single().headers["authorization"])
        }
    }

    @Test
    fun aRootAlreadyNamedIsNotRepeated() {
        serve { 204 to "" }.use { server ->
            store("${server.url}/x/MSIME-Android/").delete("devices/a.json")
            store("${server.url}/y/msime", root = "msime").delete("devices/a.json")
            assertEquals(
                listOf("DELETE /x/MSIME-Android/devices/a.json", "DELETE /y/msime/devices/a.json"),
                server.lines()
            )
        }
    }

    @Test
    fun deletingSomethingGoneSucceedsButOtherRefusalsDoNot() {
        serve { (if (it.target.endsWith("gone")) 404 else 403) to "" }.use { server ->
            assertTrue(store(server.url).delete("gone") is Remote.Ok)
            assertEquals(403, (store(server.url).delete("kept") as Remote.Failed).status)
        }
    }

    @Test
    fun listingReturnsOnlyFilesWithDecodedNamesAndIgnoresNamespacePrefixes() {
        serve {
            207 to multistatus(
                "/msime-android/devices/" to null,
                "/msime-android/devices/sub/" to null,
                "http://elsewhere/msime-android/devices/ab%20c.json" to 12L,
                "/msime-android/devices/d.json" to 3L
            )
        }.use { server ->
            val result = store(server.url).list("devices") as Remote.Ok
            assertEquals(listOf("ab c.json" to 12L, "d.json" to 3L), result.value.map { it.name to it.size })
            val request = server.requests.single()
            assertEquals("PROPFIND /msime-android/devices/", "${request.method} ${request.target}")
            assertEquals("1", request.headers["depth"])
        }
    }

    @Test
    fun aMissingDirectoryIsAnEmptyListAfterTryingBothForms() {
        serve { 404 to "" }.use { server ->
            assertEquals(0, (store(server.url).list("devices") as Remote.Ok).value.size)
            assertEquals(
                listOf("PROPFIND /msime-android/devices/", "PROPFIND /msime-android/devices"),
                server.lines()
            )
        }
    }

    @Test
    fun aServerThatOnlyAcceptsTheSlashlessFormStillLists() {
        serve {
            if (it.target.endsWith("/")) {
                409 to ""
            } else {
                207 to multistatus("/msime-android/devices/a.json" to 1L)
            }
        }.use { server ->
            assertEquals(listOf("a.json"), (store(server.url).list("devices") as Remote.Ok).value.map { it.name })
        }
    }

    @Test
    fun anUnreadableListingIsAFailureNotAnEmptyList() {
        serve { 207 to "not xml" }.use { server ->
            assertTrue(store(server.url).list("devices") is Remote.Failed)
        }
        serve { 207 to "<!DOCTYPE x [<!ENTITY a \"b\">]><multistatus/>" }.use { server ->
            assertTrue(store(server.url).list("devices") is Remote.Failed)
        }
    }

    @Test
    fun downloadWritesTheBodyAndAMissingFileReportsItsStatus() {
        serve { if (it.target.endsWith("a.zip")) 200 to "data" else 404 to "gone" }.use { server ->
            val target = scratch().resolve("out")
            assertTrue(store(server.url).download("devices/a.zip", target) is Remote.Ok)
            assertEquals("data", target.readText())
            val missing = scratch().resolve("out")
            assertEquals(404, (store(server.url).download("devices/b.zip", missing) as Remote.Failed).status)
            assertTrue(!missing.exists())
        }
    }

    @Test
    fun nothingFromAnErrorBodyIsKeptFromAServerThatEchoesTheCredential() {
        serve { 403 to "denied for u:hunter2 ${it.headers["authorization"]}" }.use { server ->
            val source = store(server.url, "u", "hunter2")
            val failed = source.download("a", scratch().resolve("o")) as Remote.Failed
            assertEquals(403, failed.status)
            assertEquals("", failed.detail)
        }
    }

    @Test
    fun transfersRetryAsSpecifiedAndUseTheSpecifiedTimeouts() {
        serve { 204 to "" }.use { server ->
            val dav = store(server.url)
            dav.delete("a")
            dav.download("a", scratch().resolve("o"))
            dav.list("d")
            assertEquals(
                listOf(NetTimeouts.SYNC_DELETE, NetTimeouts.SYNC_TRANSFER, NetTimeouts.SYNC_LIST),
                sent.requests.take(3).map { it.timeouts }
            )
            assertTrue(sent.requests.all { it.retryDelaysMillis == listOf(200L, 800L) })
        }
    }

    private fun status(rootStatus: Int, parentStatus: Int = 207): ConnectionStatus {
        serve { (if (it.target.contains("msime-android")) rootStatus else parentStatus) to "" }.use { server ->
            val outcome = store("${server.url}/dav").test()
            assertTrue(server.requests.all { it.method == "PROPFIND" && it.headers["depth"] == "0" })
            assertTrue(sent.requests.all { it.connectionTest && it.retryDelaysMillis.isEmpty() })
            return outcome
        }
    }

    @Test
    fun theConnectionTestDistinguishesEveryDocumentedOutcome() {
        assertEquals(ConnectionStatus.Connected, status(207))
        assertEquals(ConnectionStatus.Unauthorized, status(401))
        assertEquals(ConnectionStatus.Unauthorized, status(403))
        assertEquals(ConnectionStatus.WillCreate, status(404, parentStatus = 207))
        assertEquals(ConnectionStatus.WillCreate, status(409, parentStatus = 207))
        assertEquals(ConnectionStatus.WrongAddress(null), status(404, parentStatus = 404))
        assertTrue(status(500) is ConnectionStatus.Failed)
    }

    @Test
    fun anUnusableAddressGivesNoStore() {
        assertEquals(null, WebDavStore.create("", "", "msime-android", sent::send))
        assertEquals(null, WebDavStore.create("ftp://x", "", "msime-android", sent::send))
    }
}
