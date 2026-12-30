package app.msime.android.services.voice

import java.util.concurrent.Executor

class FakeCapture(val sink: CaptureSink) : Capture {
    var stopped = false

    override fun stop() {
        stopped = true
    }
}

class FakeRecorder : Recorder {
    var broken = false
    val captures = mutableListOf<FakeCapture>()
    val last: FakeCapture get() = captures.last()

    override fun start(sink: CaptureSink): Capture? = if (broken) null else FakeCapture(sink).also { captures.add(it) }

    fun speak(seconds: Double, sample: Int = 1000) {
        val pcm = ByteArray((seconds * BYTES_PER_SECOND).toInt()) {
            if (it % 2 == 0) (sample and 0xFF).toByte() else (sample shr 8).toByte()
        }
        last.sink.audio(pcm)
    }

    fun end(end: CaptureEnd = CaptureEnd.STOPPED) = last.sink.ended(end)
}

class FakeRecognition(val sink: RecognitionSink) : Recognition {
    var fed = 0L
    var finished = false
    var cancelled = false

    override fun feed(pcm: ByteArray) {
        fed += pcm.size
    }

    override fun finish() {
        finished = true
    }

    override fun cancel() {
        cancelled = true
    }
}

class FakeRecognizer : Recognizer {
    val runs = mutableListOf<FakeRecognition>()
    val last: FakeRecognition get() = runs.last()

    override fun open(sink: RecognitionSink): Recognition = FakeRecognition(sink).also { runs.add(it) }
}

class FakePolisher : Polisher {
    val asked = mutableListOf<String>()
    var done: (String) -> Unit = {}
    var cancelled = false

    override fun polish(text: String, done: (String) -> Unit): () -> Unit {
        asked.add(text)
        this.done = done
        return { cancelled = true }
    }
}

class FakeTarget : VoiceTarget {
    var editor: Long? = 1L
    var composingAccepted = true
    var composing: String? = null
    val kept = mutableListOf<String>()
    val committed = mutableListOf<String>()

    override fun current(): Long? = editor

    override fun preedit(text: String): Boolean {
        if (composingAccepted) composing = text
        return composingAccepted
    }

    override fun dropPreedit() {
        composing = null
    }

    override fun keepPreedit() {
        composing?.let(kept::add)
        composing = null
    }

    override fun commit(text: String) {
        composing = null
        committed.add(text)
    }
}

class FakeScheduler : Scheduler {
    private class Task(val due: Long, val action: () -> Unit)

    private var now = 0L
    private val tasks = mutableListOf<Task>()

    override fun after(millis: Long, action: () -> Unit): () -> Unit {
        val task = Task(now + millis, action)
        tasks.add(task)
        return { tasks.remove(task) }
    }

    fun advance(millis: Long) {
        now += millis
        val due = tasks.filter { it.due <= now }
        tasks.removeAll(due)
        due.forEach { it.action() }
    }
}

class SessionHarness {
    val recorder = FakeRecorder()
    val recognizer = FakeRecognizer()
    val polisher = FakePolisher()
    val target = FakeTarget()
    val scheduler = FakeScheduler()
    val cues = mutableListOf<Cue>()
    var vibrations = 0
    var traditional = false
    val session = VoiceSession(
        recorder = recorder,
        target = target,
        main = Executor { it.run() },
        scheduler = scheduler,
        converter = { if (traditional) it.replace('软', '軟').replace('开', '開') else it },
        cue = { cues.add(it) },
        vibrate = { vibrations++ },
        onChange = {}
    )

    val state: VoiceState get() = session.state

    fun start(
        streaming: Boolean = false,
        polish: Boolean = false,
        inline: Boolean = true,
        maxSeconds: Int? = null,
        startCue: Boolean = true,
        endCue: Boolean = true,
        startVibration: Boolean = true
    ) = session.start(
        RecordingPlan(
            recognizer = recognizer,
            polisher = if (polish) polisher else null,
            streaming = streaming,
            inlinePreedit = inline,
            maxBytes = maxSeconds?.let { it * BYTES_PER_SECOND.toLong() },
            startCue = startCue,
            endCue = endCue,
            startVibration = startVibration
        )
    )

    fun dictate(text: String) {
        start()
        recorder.speak(1.0)
        session.finish()
        recorder.end()
        recognizer.last.sink.final(text, false)
    }
}
