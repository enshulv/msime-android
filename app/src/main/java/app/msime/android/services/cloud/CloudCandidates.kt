package app.msime.android.services.cloud

import app.msime.android.net.Endpoint
import app.msime.android.net.NetFeature
import app.msime.android.net.NetRequest
import app.msime.android.net.NetTimeouts
import app.msime.android.services.CLOUD_ADDRESS
import app.msime.android.settings.boundedJson
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONTokener

class CloudCandidates(private val base: String = CLOUD_ADDRESS) {
    fun request(text: String, japanese: Boolean): NetRequest {
        val language = if (japanese) "ja-t-i0-und" else "zh-t-i0-pinyin"
        val address = "$base?text=${percentEncoded(text)}&itc=$language&num=1&ie=utf-8&oe=utf-8"
        val endpoint = requireNotNull(Endpoint.builtIn(address)) { "cloud address" }
        return NetRequest(NetFeature.CLOUD, "google", endpoint, NetTimeouts.CLOUD)
    }

    fun parse(body: String): String? {
        val document = JSONTokener(boundedJson(body)).nextValue()
        if (document is String) throw JSONException("not JSON")
        val root = document as? JSONArray ?: return null
        if (root.opt(0) != "SUCCESS") return null
        val words = root.optJSONArray(1)?.optJSONArray(0)?.optJSONArray(1) ?: return null
        return (words.opt(0) as? String)?.ifEmpty { null }
    }

    private fun percentEncoded(text: String): String = buildString {
        for (byte in text.toByteArray()) {
            val code = byte.toInt() and 0xFF
            val char = code.toChar()
            if (char in UNRESERVED) append(char) else append('%').append("%02X".format(code))
        }
    }

    private companion object {
        val UNRESERVED = (('a'..'z') + ('A'..'Z') + ('0'..'9') + listOf('-', '.', '_', '~')).toSet()
    }
}
