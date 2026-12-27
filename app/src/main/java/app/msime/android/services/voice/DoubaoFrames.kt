package app.msime.android.services.voice

import app.msime.android.settings.boundedJson
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.json.JSONArray
import org.json.JSONObject

internal sealed interface DoubaoReply {
    class Result(val text: String, val last: Boolean) : DoubaoReply

    class Error(val code: Long, val message: String) : DoubaoReply

    object Ignored : DoubaoReply
}

internal object DoubaoFrames {
    private const val VERSION_AND_HEADER: Byte = 0x11
    private const val JSON_GZIP: Byte = 0x11
    private const val DESCRIPTION: Byte = 0x11
    private const val AUDIO: Byte = 0x21
    private const val LAST_AUDIO: Byte = 0x23
    private const val RESULT = 9
    private const val FAILURE = 15

    fun request(sequence: Int, json: String): ByteArray = frame(DESCRIPTION, sequence, json.toByteArray())

    fun audio(sequence: Int, pcm: ByteArray): ByteArray = frame(AUDIO, sequence, pcm)

    fun lastAudio(sequence: Int, pcm: ByteArray): ByteArray = frame(LAST_AUDIO, -sequence, pcm)

    private fun frame(kind: Byte, sequence: Int, payload: ByteArray): ByteArray {
        val packed = ByteArrayOutputStream()
        GZIPOutputStream(packed).use { it.write(payload) }
        return ByteBuffer.allocate(12 + packed.size())
            .put(VERSION_AND_HEADER)
            .put(kind)
            .put(JSON_GZIP)
            .put(0)
            .putInt(sequence)
            .putInt(packed.size())
            .put(packed.toByteArray())
            .array()
    }

    fun parse(frame: ByteArray): DoubaoReply = try {
        read(frame)
    } catch (e: Exception) {
        DoubaoReply.Ignored
    }

    private fun read(frame: ByteArray): DoubaoReply {
        val buffer = ByteBuffer.wrap(frame)
        val headerBytes = (frame[0].toInt() and 0x0F) * 4
        val type = frame[1].toInt() and 0xFF shr 4
        val flags = frame[1].toInt() and 0x0F
        val compressed = frame[2].toInt() and 0x0F == 1
        buffer.position(headerBytes)
        if (flags and 1 != 0) buffer.int
        if (flags and 4 != 0) buffer.int
        fun payload(): String {
            val length = buffer.int
            require(length in 0..buffer.remaining())
            val bytes = ByteArray(length).also { buffer.get(it) }
            val plain = if (compressed && length > 0) GZIPInputStream(bytes.inputStream()).readBytes() else bytes
            return String(plain, Charsets.UTF_8)
        }
        return when (type) {
            RESULT -> DoubaoReply.Result(text(JSONObject(boundedJson(payload()))), flags and 2 != 0)

            FAILURE -> {
                val code = buffer.int.toLong() and 0xFFFFFFFFL
                DoubaoReply.Error(code, payload())
            }

            else -> DoubaoReply.Ignored
        }
    }

    private fun text(json: JSONObject): String {
        val result = json.opt("result") ?: json.optJSONObject("payload_msg")?.opt("result")
        return when (result) {
            is JSONObject -> result.optString("text")

            is JSONArray -> (0 until result.length()).joinToString("") {
                result.optJSONObject(it)?.optString("text").orEmpty()
            }

            else -> ""
        }
    }
}
