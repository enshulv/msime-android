package app.msime.android.services.voice.local

import app.msime.android.services.voice.SAMPLE_RATE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TranscribersTest {
    private val decoder = ScriptedDecoder()
    private val streaming = StreamingTranscriber(decoder)
    private val model = FakeSentenceModel()
    private val sentence = SentenceTranscriber(model)
    private val detector get() = model.last

    private fun speak(seconds: Double) {
        var left = (seconds * SAMPLE_RATE).toInt()
        while (left > 0) {
            val size = minOf(left, SAMPLE_RATE / 10)
            sentence.accept(FloatArray(size))
            left -= size
        }
    }

    @Test
    fun streamingTextIsTheTextSoFarTidied() {
        decoder.now = "今天 天气"
        streaming.accept(samples(0.2))

        assertEquals("今天天气", streaming.text)
    }

    @Test
    fun anEndpointKeepsTheSegmentAndStartsAFreshOne() {
        decoder.now = "今天天气"
        decoder.endpoint = true
        streaming.accept(samples(0.2))
        decoder.now = "很好"
        streaming.accept(samples(0.2))

        assertEquals(1, decoder.resets)
        assertEquals("今天天气很好", streaming.text)
    }

    @Test
    fun englishSegmentsAreSeparatedByASpace() {
        decoder.now = "hello"
        decoder.endpoint = true
        streaming.accept(samples(0.2))
        decoder.now = "world"
        streaming.accept(samples(0.2))

        assertEquals("hello world", streaming.text)
    }

    @Test
    fun finishingPadsWithSilenceBeforeTakingTheResult() {
        streaming.accept(samples(0.5))
        decoder.now = "好的"

        assertEquals("好的", streaming.finish())
        assertEquals((1.7 * SAMPLE_RATE).toInt(), decoder.heard)
        assertTrue(decoder.finished)
    }

    @Test
    fun aDetectorIsFedInFixedWindows() {
        sentence.accept(FloatArray(1300))
        sentence.accept(FloatArray(300))

        assertEquals(listOf(512, 512, 512), detector.windows)
    }

    @Test
    fun aFinishedSentenceIsDecodedOnce() {
        model.answer = { "今天是星期三." }
        detector.ready.add(samples(1.0))
        speak(0.1)

        assertEquals("今天是星期三。", sentence.text)
        assertEquals(listOf(SAMPLE_RATE), model.decoded)
    }

    @Test
    fun aDraftAppearsOnlyAfterSixTenthsOfASecondAndDropsItsFinalMark() {
        model.answer = { "今天天气。" }
        detector.voiced = true
        speak(0.5)
        assertEquals("", sentence.text)
        assertTrue(model.decoded.isEmpty())

        speak(0.2)

        assertEquals("今天天气", sentence.text)
        assertEquals(1, model.decoded.size)
    }

    @Test
    fun theDraftIsRefreshedEveryHalfSecond() {
        detector.voiced = true
        speak(2.0)

        assertEquals(3, model.decoded.size)
    }

    @Test
    fun theDraftKeepsTheAudioFromJustBeforeSpeechWasNoticed() {
        speak(1.0)
        detector.voiced = true
        speak(0.7)

        assertTrue(model.decoded.first() > (0.6 * SAMPLE_RATE).toInt())
        assertTrue(model.decoded.first() < (1.2 * SAMPLE_RATE).toInt())
    }

    @Test
    fun theFinishedSentenceReplacesItsDraft() {
        model.answer = { "今天天" }
        detector.voiced = true
        speak(1.0)
        model.answer = { "今天天气好。" }
        detector.voiced = false
        detector.ready.add(samples(1.0))
        speak(0.1)

        assertEquals("今天天气好。", sentence.text)
    }

    @Test
    fun aSoundTheDetectorDiscardsLeavesNoDraft() {
        detector.voiced = true
        speak(0.2)
        detector.voiced = false
        speak(0.5)
        detector.voiced = true
        speak(0.3)

        assertTrue(model.decoded.isEmpty())
    }

    @Test
    fun finishingDecodesTheSentenceStillBeingSpoken() {
        model.answer = { "好的。" }
        detector.onFlush = samples(0.4)
        speak(0.4)

        assertEquals("好的。", sentence.finish())
    }

    @Test
    fun silenceEndsEmpty() {
        speak(1.0)

        assertEquals("", sentence.finish())
        assertTrue(model.decoded.isEmpty())
    }

    @Test
    fun closingReleasesTheStreamButNotTheModel() {
        sentence.close()
        streaming.close()

        assertTrue(detector.closed)
        assertTrue(decoder.closed)
        assertTrue(!model.closed)
    }
}
