package app.msime.android.services.voice

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val HEADER_BYTES = 44

fun wav(pcm: ByteArray): ByteArray = ByteBuffer.allocate(HEADER_BYTES + pcm.size)
    .order(ByteOrder.LITTLE_ENDIAN)
    .put("RIFF".toByteArray())
    .putInt(HEADER_BYTES - 8 + pcm.size)
    .put("WAVEfmt ".toByteArray())
    .putInt(16)
    .putShort(1)
    .putShort(1)
    .putInt(SAMPLE_RATE)
    .putInt(BYTES_PER_SECOND)
    .putShort(2)
    .putShort(16)
    .put("data".toByteArray())
    .putInt(pcm.size)
    .put(pcm)
    .array()

class PcmBuffer {
    private val bytes = ByteArrayOutputStream()

    val size: Int get() = bytes.size()

    fun add(pcm: ByteArray) = bytes.write(pcm)

    fun contents(): ByteArray = bytes.toByteArray()
}
