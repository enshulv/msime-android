package app.msime.android.services.voice

interface PcmSource {
    val silenced: Boolean

    fun read(buffer: ByteArray): Int

    fun release()
}

class CaptureLoop(private val source: PcmSource, private val sink: CaptureSink) :
    Capture,
    Runnable {
    @Volatile
    private var stopped = false

    override fun stop() {
        stopped = true
    }

    override fun run() {
        var end = CaptureEnd.FAILED
        try {
            end = pump()
        } catch (e: Exception) {
            end = CaptureEnd.FAILED
        } finally {
            source.release()
            sink.ended(end)
        }
    }

    private fun pump(): CaptureEnd {
        val buffer = ByteArray(BYTES_PER_SECOND / 10)
        do {
            val count = source.read(buffer)
            if (count < 0) return CaptureEnd.FAILED
            if (source.silenced) return CaptureEnd.MUTED
            if (count > 0) sink.audio(buffer.copyOf(count))
        } while (!stopped)
        return CaptureEnd.STOPPED
    }
}
