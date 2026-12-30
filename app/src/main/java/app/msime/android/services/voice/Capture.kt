package app.msime.android.services.voice

interface PcmSource {
    val silenced: Boolean

    fun open(): Boolean = true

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
            if (stopped && end == CaptureEnd.FAILED) end = CaptureEnd.STOPPED
            source.release()
            sink.ended(end)
        }
    }

    private fun pump(): CaptureEnd {
        if (stopped) return CaptureEnd.STOPPED
        if (!source.open()) return CaptureEnd.FAILED
        val buffer = ByteArray(BYTES_PER_SECOND / 10)
        while (!stopped) {
            val count = source.read(buffer)
            if (count < 0) return CaptureEnd.FAILED
            if (source.silenced) return CaptureEnd.MUTED
            if (count > 0) sink.audio(buffer.copyOf(count))
        }
        return CaptureEnd.STOPPED
    }
}
