package app.msime.android.asrcheck

import android.content.Context
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.msime.android.resources.InstallResult
import app.msime.android.resources.SPEECH_DETECTOR
import app.msime.android.resources.SPEECH_DETECTOR_FILE
import app.msime.android.resources.optionalResources
import app.msime.android.services.voice.BYTES_PER_SECOND
import app.msime.android.services.voice.RecognitionSink
import app.msime.android.services.voice.Scheduler
import app.msime.android.services.voice.VoiceStatus
import app.msime.android.services.voice.local.InstalledModels
import app.msime.android.services.voice.local.LocalAsrModel
import app.msime.android.services.voice.local.LocalVoice
import app.msime.android.services.voice.local.installedAsrRuntime
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val CHUNK_MILLIS = 100
private const val CHUNK_BYTES = BYTES_PER_SECOND * CHUNK_MILLIS / 1000
private const val REPEATS = 10
private const val ANSWER_SECONDS = 180L
private const val SETTLE_MILLIS = 3_000L
private const val RIFF_HEADER = 12

private class Heard : RecognitionSink {
    private val ended = CountDownLatch(1)

    @Volatile
    var firstPartialAt = 0L

    @Volatile
    var endedAt = 0L

    @Volatile
    var outcome = ""

    @Volatile
    var endings = 0

    override fun partial(text: String) {
        if (firstPartialAt == 0L) firstPartialAt = SystemClock.elapsedRealtime()
    }

    override fun final(text: String, incomplete: Boolean) = end(text)

    override fun failed(status: VoiceStatus) = end("FAILED $status")

    fun await(): String {
        check(ended.await(ANSWER_SECONDS, TimeUnit.SECONDS)) { "no answer within $ANSWER_SECONDS s" }
        return outcome
    }

    private fun end(text: String) {
        outcome = text
        endings++
        endedAt = SystemClock.elapsedRealtime()
        ended.countDown()
    }
}

class AsrCheck(private val context: Context, private val inputs: File, private val say: (String) -> Unit) {
    private val store = optionalResources(context)
    private val work = Executors.newSingleThreadExecutor()

    fun run(modelId: String) {
        val model = LocalAsrModel.values().single { it.id == modelId }
        install(model.id, File(inputs, "${model.id}.tar.bz2"))
        install(SPEECH_DETECTOR, File(inputs, SPEECH_DETECTOR_FILE))
        val handler = Handler(Looper.getMainLooper())
        val local = LocalVoice(
            installedAsrRuntime(),
            InstalledModels { store.ready(it)?.directory },
            Runtime.getRuntime().availableProcessors(),
            work,
            Scheduler { millis, action ->
                val task = Runnable(action)
                handler.postDelayed(task, millis)
                val cancel: () -> Unit = { handler.removeCallbacks(task) }
                cancel
            }
        )
        check(local.ready(model)) { "model is not ready" }
        memory("before loading")
        val recordings = File(inputs, "wavs").listFiles().orEmpty().sorted().map { it.name to samples(it) }
        check(recordings.isNotEmpty()) { "no recordings" }
        val spoken = recordings.associate { (name, pcm) -> name to speak(local, model, name, pcm) }
        memory("after recognising")
        repeatAfterCancel(local, model, recordings.first().second, spoken.getValue(recordings.first().first))
        memory("after cancel and repeat")
        local.memoryTight()
        Thread.sleep(SETTLE_MILLIS)
        memory("after release")
        local.close()
        work.shutdown()
    }

    private fun install(id: String, source: File) {
        if (store.ready(id) != null) return
        val started = SystemClock.elapsedRealtime()
        val result = source.inputStream().use { store.import(id, it) }
        say("import $id $result ${SystemClock.elapsedRealtime() - started} ms")
        check(result == InstallResult.INSTALLED) { "cannot install $id" }
    }

    private fun speak(local: LocalVoice, model: LocalAsrModel, name: String, pcm: ByteArray): String {
        val heard = Heard()
        val started = SystemClock.elapsedRealtime()
        val run = local.recognizer(model, "zh-cn").open(heard)
        chunks(pcm).forEachIndexed { index, chunk ->
            val due = started + (index + 1L) * CHUNK_MILLIS
            Thread.sleep((due - SystemClock.elapsedRealtime()).coerceAtLeast(0))
            run.feed(chunk)
        }
        val released = SystemClock.elapsedRealtime()
        run.finish()
        val text = heard.await()
        val first = if (heard.firstPartialAt == 0L) -1 else heard.firstPartialAt - started
        say(
            "wav $name audio=${pcm.size * 1000L / BYTES_PER_SECOND}ms first=${first}ms " +
                "final-after-release=${heard.endedAt - released}ms total=${heard.endedAt - started}ms text=$text"
        )
        check(text.isNotBlank() && !text.startsWith("FAILED")) { "no text for $name" }
        return text
    }

    private fun repeatAfterCancel(local: LocalVoice, model: LocalAsrModel, pcm: ByteArray, expected: String) {
        val recognizer = local.recognizer(model, "zh-cn")
        var matching = 0
        repeat(REPEATS) {
            val abandoned = Heard()
            val first = recognizer.open(abandoned)
            chunks(pcm).take(REPEATS).forEach(first::feed)
            first.cancel()
            val heard = Heard()
            val second = recognizer.open(heard)
            chunks(pcm).forEach(second::feed)
            second.finish()
            if (heard.await() == expected && heard.endings == 1) matching++
            check(abandoned.endings == 0) { "a cancelled run answered: ${abandoned.outcome}" }
        }
        say("cancel-and-repeat $matching/$REPEATS match the paced run")
    }

    private fun chunks(pcm: ByteArray): List<ByteArray> =
        (pcm.indices step CHUNK_BYTES).map { pcm.copyOfRange(it, minOf(it + CHUNK_BYTES, pcm.size)) }

    private fun memory(moment: String) {
        val peak = File("/proc/self/status").readLines().first { it.startsWith("VmHWM") }.substringAfter(':').trim()
        say("memory $moment pss=${Debug.getPss()} kB peak-rss=$peak")
    }

    private fun samples(wav: File): ByteArray {
        val bytes = wav.readBytes()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var at = RIFF_HEADER
        while (at + 8 <= bytes.size) {
            val name = String(bytes, at, 4, Charsets.US_ASCII)
            val size = buffer.getInt(at + 4)
            if (name == "fmt ") {
                val channels = buffer.getShort(at + 10).toInt()
                val rate = buffer.getInt(at + 12)
                val bits = buffer.getShort(at + 22).toInt()
                check(channels == 1 && rate * 2 == BYTES_PER_SECOND && bits == 16) { "${wav.name} is not 16 kHz mono" }
            }
            if (name == "data") return bytes.copyOfRange(at + 8, minOf(at + 8 + size, bytes.size))
            at += 8 + size + size % 2
        }
        error("${wav.name} has no audio")
    }
}
