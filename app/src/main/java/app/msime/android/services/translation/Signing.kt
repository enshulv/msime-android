package app.msime.android.services.translation

import java.net.URLEncoder
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal const val TENCENT_CONTENT_TYPE = "application/json; charset=utf-8"

internal object Signing {
    fun tencentAuthorization(
        secretId: String,
        secretKey: String,
        host: String,
        action: String,
        body: ByteArray,
        timestampSeconds: Long
    ): String {
        val date = Instant.ofEpochSecond(timestampSeconds).atZone(ZoneOffset.UTC).toLocalDate().toString()
        val signedHeaders = "content-type;host;x-tc-action"
        val request = "POST\n/\n\ncontent-type:$TENCENT_CONTENT_TYPE\nhost:$host\n" +
            "x-tc-action:${action.lowercase()}\n\n$signedHeaders\n${sha256(body)}"
        val scope = "$date/tmt/tc3_request"
        val toSign = "TC3-HMAC-SHA256\n$timestampSeconds\n$scope\n${sha256(request.toByteArray())}"
        var key = hmac("HmacSHA256", "TC3$secretKey".toByteArray(), date)
        key = hmac("HmacSHA256", key, "tmt")
        key = hmac("HmacSHA256", key, "tc3_request")
        return "TC3-HMAC-SHA256 Credential=$secretId/$scope, SignedHeaders=$signedHeaders, " +
            "Signature=${hex(hmac("HmacSHA256", key, toSign))}"
    }

    fun aliyunSignature(params: Map<String, String>, secret: String): String {
        val canonical = formEncode(params.toSortedMap())
        val toSign = "POST&${percent("/")}&${percent(canonical)}"
        return Base64.getEncoder().encodeToString(hmac("HmacSHA1", "$secret&".toByteArray(), toSign))
    }

    fun niutransAuth(apiKey: String, params: Map<String, String>): String {
        val raw = (params + ("apikey" to apiKey)).toSortedMap().entries.joinToString("&") { "${it.key}=${it.value}" }
        return hex(MessageDigest.getInstance("MD5").digest(raw.toByteArray()))
    }

    fun formEncode(params: Map<String, String>): String =
        params.entries.joinToString("&") { "${percent(it.key)}=${percent(it.value)}" }

    fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

    private fun percent(text: String): String =
        URLEncoder.encode(text, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

    private fun hmac(algorithm: String, key: ByteArray, message: String): ByteArray {
        val mac = Mac.getInstance(algorithm)
        mac.init(SecretKeySpec(key, algorithm))
        return mac.doFinal(message.toByteArray())
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
}
