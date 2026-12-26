package app.msime.android.services.voice.local

import app.msime.android.services.voice.SAMPLE_RATE

private const val TAIL_SILENCE_SAMPLES = SAMPLE_RATE * 12 / 10
private const val DETECTOR_WINDOW = 512
private const val LEAD_IN_WINDOWS = 10
private const val FIRST_DRAFT_SAMPLES = SAMPLE_RATE * 6 / 10
private const val DRAFT_STEP_SAMPLES = SAMPLE_RATE / 2
private const val DRAFT_TRAILING_MARKS = "。，.,"

sealed interface Transcriber : AutoCloseable {
    val text: String

    fun accept(samples: FloatArray)

    fun finish(): String

    override fun close()
}

class StreamingTranscriber(private val decoder: StreamingDecoder) : Transcriber {
    private val segments = mutableListOf<String>()

    override var text = ""
        private set

    override fun accept(samples: FloatArray) {
        decoder.accept(samples)
        var current = decoder.text()
        if (decoder.atEndpoint()) {
            if (current.isNotBlank()) segments.add(current)
            current = ""
            decoder.reset()
        }
        text = joined(segments, current)
    }

    override fun finish(): String {
        decoder.accept(FloatArray(TAIL_SILENCE_SAMPLES))
        decoder.finishInput()
        text = joined(segments, decoder.text())
        return text
    }

    override fun close() = decoder.close()
}

class SentenceTranscriber(private val model: SentenceModel) : Transcriber {
    private val detector = model.detector()
    private val sentences = mutableListOf<String>()
    private val window = FloatArray(DETECTOR_WINDOW)
    private var filled = 0
    private val spoken = SpokenAudio()
    private var draft = ""

    override var text = ""
        private set

    override fun accept(samples: FloatArray) {
        var read = 0
        while (read < samples.size) {
            val count = minOf(DETECTOR_WINDOW - filled, samples.size - read)
            samples.copyInto(window, filled, read, read + count)
            filled += count
            read += count
            if (filled == DETECTOR_WINDOW) {
                filled = 0
                hear(window.copyOf())
            }
        }
    }

    override fun finish(): String {
        detector.flush()
        takeSentences()
        draft = ""
        refresh()
        return text
    }

    override fun close() = detector.close()

    private fun hear(samples: FloatArray) {
        detector.accept(samples)
        if (takeSentences()) {
            refresh()
            return
        }
        if (!detector.speaking()) {
            spoken.fellSilent(samples)
            draft = ""
        } else {
            spoken.add(samples)
            if (spoken.draftDue()) draft = model.decode(spoken.collect()).trimEnd { it in DRAFT_TRAILING_MARKS }
        }
        refresh()
    }

    private fun takeSentences(): Boolean {
        var taken = false
        while (true) {
            val sentence = detector.take() ?: break
            sentences.add(model.decode(sentence))
            taken = true
        }
        if (taken) {
            spoken.clear()
            draft = ""
        }
        return taken
    }

    private fun refresh() {
        text = joined(sentences, draft)
    }
}

private class SpokenAudio {
    private val leadIn = ArrayDeque<FloatArray>()
    private val speech = mutableListOf<FloatArray>()
    private var speechSamples = 0
    private var draftedAt = 0

    fun add(window: FloatArray) {
        speech.add(window)
        speechSamples += window.size
    }

    fun fellSilent(window: FloatArray) {
        forgetSpeech()
        leadIn.addLast(window)
        if (leadIn.size > LEAD_IN_WINDOWS) leadIn.removeFirst()
    }

    fun draftDue(): Boolean {
        val threshold = if (draftedAt == 0) FIRST_DRAFT_SAMPLES else draftedAt + DRAFT_STEP_SAMPLES
        return speechSamples >= threshold
    }

    fun collect(): FloatArray {
        draftedAt = speechSamples
        val parts = leadIn + speech
        val whole = FloatArray(parts.sumOf { it.size })
        var at = 0
        for (part in parts) {
            part.copyInto(whole, at)
            at += part.size
        }
        return whole
    }

    fun clear() {
        forgetSpeech()
        leadIn.clear()
    }

    private fun forgetSpeech() {
        speech.clear()
        speechSamples = 0
        draftedAt = 0
    }
}

private fun joined(finished: List<String>, current: String): String =
    tidyTranscript((finished + current).filter { it.isNotBlank() }.joinToString(" "))
