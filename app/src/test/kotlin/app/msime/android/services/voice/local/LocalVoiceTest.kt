package app.msime.android.services.voice.local

import app.msime.android.resources.SPEECH_DETECTOR
import app.msime.android.resources.SPEECH_DETECTOR_FILE
import app.msime.android.services.voice.FakeScheduler
import app.msime.android.services.voice.VoiceProblem
import app.msime.android.services.voice.VoiceStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalVoiceTest {
    private val runtime = FakeRuntime()
    private val installed = FakeInstalled(LocalAsrModel.STREAMING.id, LocalAsrModel.SENSE_VOICE.id, SPEECH_DETECTOR)
    private val work = QueuedExecutor()
    private val sink = CollectingSink()
    private var cores = 8

    private fun voice(present: AsrRuntime? = runtime) = LocalVoice(present, installed, cores, work, FakeScheduler())

    private fun streamingModel() = runtime.models.single() as FakeStreamingModel

    @Test
    fun aModelIsReadyOnlyWhenTheRuntimeAndItsFilesArePresent() {
        assertTrue(voice().ready(LocalAsrModel.STREAMING))
        assertFalse(voice(null).ready(LocalAsrModel.STREAMING))
        assertFalse(voice().ready(LocalAsrModel.OFFLINE))
    }

    @Test
    fun onlySentenceModelsNeedTheSpeechDetector() {
        installed.present.remove(SPEECH_DETECTOR)

        assertTrue(voice().ready(LocalAsrModel.STREAMING))
        assertFalse(voice().ready(LocalAsrModel.SENSE_VOICE))
    }

    @Test
    fun audioArrivingWhileTheModelLoadsIsNotLost() {
        val run = voice().recognizer(LocalAsrModel.STREAMING, "zh-cn").open(sink)
        run.feed(pcm(0.2))
        run.feed(pcm(0.2))
        assertTrue(runtime.requests.isEmpty())

        work.run()

        assertEquals(6400, streamingModel().last.heard)
    }

    @Test
    fun partialsAreReportedOnlyWhenTheTextChangesAndTheFinalOnce() {
        val run = voice().recognizer(LocalAsrModel.STREAMING, "zh-cn").open(sink)
        work.run()
        val decoder = streamingModel().last
        decoder.now = "今天"
        run.feed(pcm(0.2))
        run.feed(pcm(0.2))
        work.run()
        decoder.now = "今天天气"
        run.feed(pcm(0.2))
        run.finish()
        work.run()

        assertEquals(listOf("今天", "今天天气"), sink.partials)
        assertEquals(listOf("今天天气"), sink.finals)
        assertTrue(decoder.closed)
    }

    @Test
    fun aCancelledRunReportsNothingAndReleasesItsStream() {
        val run = voice().recognizer(LocalAsrModel.STREAMING, "zh-cn").open(sink)
        work.run()
        streamingModel().last.now = "今天"
        run.feed(pcm(0.2))
        run.cancel()
        run.finish()
        work.run()

        assertTrue(sink.partials.isEmpty())
        assertTrue(sink.finals.isEmpty())
        assertTrue(streamingModel().last.closed)
    }

    @Test
    fun aRunCancelledBeforeItStartedDoesNotLoadAModel() {
        voice().recognizer(LocalAsrModel.STREAMING, "zh-cn").open(sink).cancel()
        work.run()

        assertTrue(runtime.requests.isEmpty())
    }

    @Test
    fun aLoadFailureSaysSoOnce() {
        runtime.broken = true
        val run = voice().recognizer(LocalAsrModel.STREAMING, "zh-cn").open(sink)
        run.feed(pcm(0.2))
        run.finish()
        work.run()

        assertEquals(listOf<VoiceStatus>(VoiceStatus.Problem(VoiceProblem.LOCAL_LOAD_FAILED)), sink.failures)
        assertTrue(sink.finals.isEmpty())
    }

    @Test
    fun aDecodingFailureSaysSoOnceAndReleasesTheStream() {
        val run = voice().recognizer(LocalAsrModel.STREAMING, "zh-cn").open(sink)
        work.run()
        streamingModel().last.broken = true
        run.feed(pcm(0.2))
        run.feed(pcm(0.2))
        run.finish()
        work.run()

        assertEquals(listOf<VoiceStatus>(VoiceStatus.Problem(VoiceProblem.LOCAL_FAILED)), sink.failures)
        assertTrue(sink.finals.isEmpty())
        assertTrue(streamingModel().last.closed)
    }

    @Test
    fun modelFilesRemovedBeforeLoadingFailTheRun() {
        val recognizer = voice().recognizer(LocalAsrModel.STREAMING, "zh-cn")
        installed.present.clear()

        recognizer.open(sink)
        work.run()

        assertEquals(1, sink.failures.size)
    }

    @Test
    fun halfTheCoresDecodeWithinOneToFour() {
        for ((count, threads) in listOf(1 to 1, 4 to 2, 8 to 4, 16 to 4)) {
            cores = count
            runtime.requests.clear()
            voice().recognizer(LocalAsrModel.STREAMING, "zh-cn").open(sink)
            work.run()

            assertEquals(threads, runtime.requests.single().threads)
        }
    }

    @Test
    fun onlySenseVoiceTakesTheLanguageAndOnlyForEnglish() {
        fun language(model: LocalAsrModel, chosen: String): String {
            runtime.requests.clear()
            voice().recognizer(model, chosen).open(sink)
            work.run()
            return runtime.requests.single().language
        }

        assertEquals("en", language(LocalAsrModel.SENSE_VOICE, "en"))
        assertEquals("auto", language(LocalAsrModel.SENSE_VOICE, "zh-cn"))
        assertEquals("auto", language(LocalAsrModel.STREAMING, "en"))
    }

    @Test
    fun aSentenceModelIsGivenTheSpeechDetectorFile() {
        voice().recognizer(LocalAsrModel.SENSE_VOICE, "zh-cn").open(sink)
        work.run()

        assertEquals(SPEECH_DETECTOR_FILE, runtime.requests.single().vad?.name)
    }

    @Test
    fun theSettingValueNamesTheModelAndUnknownOnesFallBack() {
        assertEquals(LocalAsrModel.SENSE_VOICE, LocalAsrModel.of("sense-voice-small"))
        assertEquals(LocalAsrModel.OFFLINE, LocalAsrModel.of("x-asr-zh-en-offline"))
        assertEquals(LocalAsrModel.STREAMING, LocalAsrModel.of("gone"))
    }
}
