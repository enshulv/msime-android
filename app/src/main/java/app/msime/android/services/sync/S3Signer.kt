package app.msime.android.services.sync

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal class S3Request(
    val method: String,
    val host: String,
    val path: String,
    val query: List<Pair<String, String>>,
    val extraHeaders: List<Pair<String, String>> = emptyList()
)

internal class S3Signed(val encodedPath: String, val encodedQuery: String, val headers: List<Pair<String, String>>)

internal class S3Signer(private val accessKey: String, private val secretKey: String, private val region: String) {
    fun sign(request: S3Request, payloadHash: String, atMillis: Long): S3Signed {
        val time = utc("yyyyMMdd'T'HHmmss'Z'", atMillis)
        val date = time.take(8)
        val scope = "$date/$region/$SERVICE/aws4_request"
        val path = encodePath(request.path)
        val query = encodeQuery(request.query)
        val headers = canonicalHeaders(
            request.extraHeaders +
                listOf("host" to request.host, "x-amz-content-sha256" to payloadHash, "x-amz-date" to time)
        )
        val signedNames = headers.joinToString(";") { it.first }
        val canonical = listOf(
            request.method,
            path,
            query,
            headers.joinToString("") { "${it.first}:${it.second}\n" },
            signedNames,
            payloadHash
        ).joinToString("\n")
        val toSign = "$ALGORITHM\n$time\n$scope\n${sha256Hex(canonical.toByteArray())}"
        val key = listOf(date, region, SERVICE, "aws4_request")
            .fold("AWS4$secretKey".toByteArray()) { previous, part -> hmac(previous, part) }
        val authorization = "$ALGORITHM Credential=$accessKey/$scope, SignedHeaders=$signedNames, " +
            "Signature=${hex(hmac(key, toSign))}"
        val sent = request.extraHeaders + listOf(
            "x-amz-content-sha256" to payloadHash,
            "x-amz-date" to time,
            "Authorization" to authorization
        )
        return S3Signed(path, query, sent)
    }

    private fun canonicalHeaders(headers: List<Pair<String, String>>): List<Pair<String, String>> = headers
        .map { (name, value) -> name.lowercase(Locale.ROOT) to value.trim().replace(WHITESPACE, " ") }
        .sortedBy { it.first }

    private fun utc(pattern: String, atMillis: Long): String = SimpleDateFormat(pattern, Locale.ROOT)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }
        .format(Date(atMillis))

    private fun hmac(key: ByteArray, data: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data.toByteArray())
    }

    companion object {
        private const val ALGORITHM = "AWS4-HMAC-SHA256"
        private const val SERVICE = "s3"
        private val WHITESPACE = Regex("\\s+")

        fun encodePath(path: String): String = percentEncode(path, keep = "/")

        fun encodeQuery(query: List<Pair<String, String>>): String = query
            .map { percentEncode(it.first) to percentEncode(it.second) }
            .sortedWith(compareBy<Pair<String, String>> { it.first }.thenBy { it.second })
            .joinToString("&") { "${it.first}=${it.second}" }
    }
}
