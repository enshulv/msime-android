package app.msime.android.services.sync

import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Test

class S3SignerTest {
    private val signer = S3Signer("AKIAIOSFODNN7EXAMPLE", "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY", "us-east-1")
    private val host = "examplebucket.s3.amazonaws.com"
    private val at = 1369353600000L
    private val emptyHash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"

    private fun signature(
        method: String,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        extra: List<Pair<String, String>> = emptyList(),
        payload: String = emptyHash
    ): String {
        val signed = signer.sign(S3Request(method, host, path, query, extra), payload, at)
        val authorization = signed.headers.toMap().getValue("Authorization")
        assertEquals("20130524T000000Z", signed.headers.toMap()["x-amz-date"])
        assertEquals(payload, signed.headers.toMap()["x-amz-content-sha256"])
        return authorization.substringAfter("Signature=")
    }

    @Test
    fun publishedGetObjectVector() {
        assertEquals(
            "f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41",
            signature("GET", "/test.txt", extra = listOf("range" to "bytes=0-9"))
        )
    }

    @Test
    fun publishedListVector() {
        assertEquals(
            "34b48302e7b5fa45bde8084f4b7868a86f0a534bc59db6670ed5711ef69dc6f7",
            signature("GET", "/", query = listOf("prefix" to "J", "max-keys" to "2"))
        )
    }

    @Test
    fun publishedValuelessQueryVector() {
        assertEquals(
            "fea454ca298b7da1c68078a5d1bdbfbbe0d65c699e0f91ac7a200a0136783543",
            signature("GET", "/", query = listOf("lifecycle" to ""))
        )
    }

    @Test
    fun publishedPutObjectVector() {
        val payload = sha256Hex("Welcome to Amazon S3.".toByteArray())
        assertEquals(
            "98ad721746da40c64f1a55b78f14c238d841ea1380cd77a1b5971af0ece108bd",
            signature(
                "PUT",
                "/test\$file.text",
                extra = listOf(
                    "date" to "Fri, 24 May 2013 00:00:00 GMT",
                    "x-amz-storage-class" to "REDUCED_REDUNDANCY"
                ),
                payload = payload
            )
        )
    }

    @Test
    fun theAuthorizationNamesTheCredentialScopeAndSignedHeaders() {
        val headers = signer.sign(S3Request("GET", host, "/", emptyList()), emptyHash, at).headers.toMap()
        assertEquals(
            "AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request, " +
                "SignedHeaders=host;x-amz-content-sha256;x-amz-date",
            headers.getValue("Authorization").substringBefore(", Signature=")
        )
    }

    @Test
    fun theSignatureDoesNotDependOnTheDeviceLocaleOrTimeZone() {
        val locale = Locale.getDefault()
        val zone = TimeZone.getDefault()
        try {
            Locale.setDefault(Locale("ar", "EG"))
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
            publishedGetObjectVector()
        } finally {
            Locale.setDefault(locale)
            TimeZone.setDefault(zone)
        }
    }

    @Test
    fun keysAreEncodedOnceKeepingOnlyUnreservedCharactersAndSlashes() {
        assertEquals("/a%20b/%E5%A4%87%2B%3D~-_./%25", S3Signer.encodePath("/a b/备+=~-_./%"))
        assertEquals("a=%2F&b=%202&b=1", S3Signer.encodeQuery(listOf("b" to "1", "a" to "/", "b" to " 2")))
    }
}
