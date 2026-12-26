package app.msime.android.services.sync

import java.io.File
import java.security.MessageDigest

private const val UNRESERVED = "-_.~"
private const val HEX = "0123456789abcdef"

internal fun percentEncode(text: String, keep: String = ""): String = buildString {
    for (byte in text.toByteArray()) {
        val code = byte.toInt() and 0xFF
        val char = code.toChar()
        if (code < 0x80 && (char.isLetterOrDigit() || char in UNRESERVED || char in keep)) {
            append(char)
        } else {
            append('%').append(HEX[code shr 4].uppercaseChar()).append(HEX[code and 15].uppercaseChar())
        }
    }
}

internal fun hex(bytes: ByteArray): String = buildString {
    for (byte in bytes) {
        append(HEX[(byte.toInt() and 0xFF) shr 4]).append(HEX[byte.toInt() and 15])
    }
}

internal fun sha256Hex(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

internal fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(65536)
        while (true) {
            val count = input.read(buffer)
            if (count == -1) break
            digest.update(buffer, 0, count)
        }
    }
    return hex(digest.digest())
}
