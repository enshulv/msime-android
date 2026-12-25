package app.msime.android.net

enum class FailureKind { UNREACHABLE, TIMEOUT, REJECTED, TOO_LARGE, NOT_JSON, NO_CONTENT }

sealed interface NetResult {
    class Success(val status: Int, val headers: Map<String, String>, val body: ByteArray) : NetResult {
        override fun toString() = "Success($status)"
    }

    class Failure(
        val kind: FailureKind,
        val status: Int? = null,
        val headers: Map<String, String> = emptyMap(),
        val errorBody: ByteArray = ByteArray(0)
    ) : NetResult {
        fun detail(maxBytes: Int = DETAIL_BYTES): String {
            var end = minOf(maxBytes, errorBody.size)
            while (end > 0 && end < errorBody.size && errorBody[end].toInt() and 0xC0 == 0x80) end--
            return String(errorBody, 0, end, Charsets.UTF_8)
        }

        override fun toString() = "Failure($kind, $status)"
    }

    class Refused(val reason: NetRefusal) : NetResult {
        override fun toString() = "Refused($reason)"
    }

    object Cancelled : NetResult {
        override fun toString() = "Cancelled"
    }

    companion object {
        const val DETAIL_BYTES = 200
    }
}

sealed interface Decoded<out T> {
    class Value<T>(val value: T) : Decoded<T>

    class Failed(val kind: FailureKind) : Decoded<Nothing>
}

fun <T : Any> NetResult.Success.decode(parse: (String) -> T?): Decoded<T> {
    val value = try {
        parse(String(body, Charsets.UTF_8))
    } catch (e: Exception) {
        return Decoded.Failed(FailureKind.NOT_JSON)
    }
    return if (value == null) Decoded.Failed(FailureKind.NO_CONTENT) else Decoded.Value(value)
}
