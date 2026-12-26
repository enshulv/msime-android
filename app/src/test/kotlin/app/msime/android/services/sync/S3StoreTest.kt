package app.msime.android.services.sync

import app.msime.android.net.Exchange
import app.msime.android.net.FakeServer
import app.msime.android.net.save
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun page(keys: List<Pair<String, Long>>, next: String? = null): String =
    "<?xml version=\"1.0\"?><ListBucketResult xmlns=\"http://s3.amazonaws.com/doc/2006-03-01/\">" +
        "<IsTruncated>${next != null}</IsTruncated>" +
        (next?.let { "<NextContinuationToken>$it</NextContinuationToken>" } ?: "") +
        keys.joinToString("") { "<Contents><Key>${it.first}</Key><Size>${it.second}</Size></Contents>" } +
        "<CommonPrefixes><Prefix>msime/msime-android/devices/x/</Prefix></CommonPrefixes>" +
        "</ListBucketResult>"

class S3StoreTest {
    private val sent = Sent()

    private fun config(endpoint: String, pathStyle: Boolean = true) = S3Config(endpoint, "bkt", "eu-west-1", pathStyle)

    private fun store(endpoint: String, root: String = "msime/msime-android"): S3Store {
        sent.vault.save("sync.s3_access_key", "AKID", endpoint)
        sent.vault.save("sync.s3_secret_key", "secret", endpoint)
        return S3Store.create(config(endpoint), root.split("/").filter { it.isNotEmpty() }, sent::send) { 0L }!!
    }

    private fun serve(handler: (Exchange) -> Unit) = FakeServer(handler = handler)

    @Test
    fun objectsArePutUnderTheBucketAndRootWithASignedPayloadHash() {
        serve { it.respond(200) }.use { server ->
            val source = scratch().write("f", "hello")
            assertTrue(store(server.url).upload("devices/a b.json", source) is Remote.Ok)
            val put = server.requests.single()
            assertEquals("PUT /bkt/msime/msime-android/devices/a%20b.json", "${put.method} ${put.target}")
            assertEquals(sha256Hex("hello".toByteArray()), put.headers["x-amz-content-sha256"])
            assertEquals("19700101T000000Z", put.headers["x-amz-date"])
            val authorization = put.headers.getValue("authorization")
            assertTrue(
                authorization,
                authorization.startsWith("AWS4-HMAC-SHA256 Credential=AKID/19700101/eu-west-1/s3/")
            )
            assertEquals("127.0.0.1:${server.port}", put.headers["host"])
        }
    }

    @Test
    fun theSignatureSentMatchesTheRequestSent() {
        serve { it.respond(200, page(emptyList())) }.use { server ->
            store(server.url).list("devices")
            val request = server.requests.single()
            val expected = S3Signer("AKID", "secret", "eu-west-1").sign(
                S3Request(
                    "GET",
                    "127.0.0.1:${server.port}",
                    "/bkt",
                    listOf("delimiter" to "/", "list-type" to "2", "prefix" to "msime/msime-android/devices/")
                ),
                sha256Hex(ByteArray(0)),
                0L
            )
            assertEquals("/bkt?${expected.encodedQuery}", request.target)
            assertEquals(expected.headers.toMap()["Authorization"], request.headers["authorization"])
        }
    }

    @Test
    fun listingFollowsContinuationTokensAndKeepsDirectChildrenOnly() {
        serve {
            val body = if (it.request.target.contains("continuation-token=a%2Bb%3D")) {
                page(listOf("msime/msime-android/devices/2.json" to 7L))
            } else {
                page(
                    listOf(
                        "msime/msime-android/devices/" to 0L,
                        "msime/msime-android/devices/1.json" to 5L,
                        "msime/msime-android/devices/x/deep.zip" to 9L
                    ),
                    next = "a+b="
                )
            }
            it.respond(200, body)
        }.use { server ->
            val result = store(server.url).list("devices") as Remote.Ok
            assertEquals(listOf("1.json" to 5L, "2.json" to 7L), result.value.map { it.name to it.size })
            assertEquals(2, server.requests.size)
        }
    }

    @Test
    fun aTruncatedListingNeverEndsAtTheThousandPageCapAsComplete() {
        serve { it.respond(200, page(emptyList(), next = "again"), keepAlive = true) }.use { server ->
            assertTrue(store(server.url).list("devices") is Remote.Failed)
            assertEquals(1000, server.requests.size)
        }
    }

    @Test
    fun anEmptyPrefixMeansTheBucketRoot() {
        serve { it.respond(200) }.use { server ->
            store(server.url, root = "").delete("devices/a.json")
            assertEquals("/bkt/devices/a.json", server.requests.single().target)
        }
    }

    @Test
    fun virtualHostStylePutsTheBucketInTheHostName() {
        val store = S3Store.create(
            config("https://s3.example.com:9000/base", pathStyle = false),
            listOf("p"),
            sent::send
        ) { 0L }!!
        assertEquals("https://bkt.s3.example.com:9000/base/p/k%20k", store.address("k k"))
    }

    @Test
    fun anEndpointWithoutASchemeIsHttps() {
        val store = S3Store.create(config("s3.example.com"), emptyList(), sent::send) { 0L }!!
        assertEquals("https://s3.example.com/bkt/k", store.address("k"))
    }

    @Test
    fun theConnectionTestAsksForOneObjectAndExplainsRedirects() {
        serve { it.respond(200, page(emptyList())) }.use { server ->
            assertEquals(ConnectionStatus.Connected, store(server.url).test())
            assertTrue(server.requests.single().target.contains("max-keys=1"))
            assertTrue(sent.requests.single().connectionTest)
        }
        serve { it.respond(301, headers = listOf("x-amz-bucket-region: ap-east-1")) }.use { server ->
            assertEquals(ConnectionStatus.WrongAddress("ap-east-1"), store(server.url).test())
        }
        serve { it.respond(403) }.use { server ->
            assertEquals(ConnectionStatus.Unauthorized, store(server.url).test())
        }
        serve { it.respond(404) }.use { server ->
            assertEquals(ConnectionStatus.WrongAddress(null), store(server.url).test())
        }
    }

    @Test
    fun aMissingObjectIsDeletedSuccessfullyAndADownloadReportsIt() {
        serve { it.respond(404) }.use { server ->
            assertTrue(store(server.url).delete("a") is Remote.Ok)
            assertEquals(404, (store(server.url).download("a", scratch().resolve("o")) as Remote.Failed).status)
        }
    }
}
