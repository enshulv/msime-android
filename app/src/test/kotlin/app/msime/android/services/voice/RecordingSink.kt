package app.msime.android.services.voice

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class RecordingSink : RecognitionSink {
    val events = LinkedBlockingQueue<Any>()

    override fun partial(text: String) {
        events.add("partial:$text")
    }

    override fun final(text: String, incomplete: Boolean) {
        events.add(if (incomplete) "incomplete:$text" else "final:$text")
    }

    override fun failed(status: VoiceStatus) {
        events.add(status)
    }

    fun next(): Any = requireNotNull(events.poll(5, TimeUnit.SECONDS)) { "no recognition event" }
}
