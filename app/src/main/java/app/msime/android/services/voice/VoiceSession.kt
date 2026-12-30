package app.msime.android.services.voice

import app.msime.android.net.FailureReason
import java.util.concurrent.Executor
import kotlin.math.sqrt

enum class VoicePhase { IDLE, RECORDING, RECOGNIZING, POLISHING }

sealed interface VoiceStatus {
    data class Problem(val problem: VoiceProblem) : VoiceStatus

    data class Failed(val reason: String) : VoiceStatus

    data class Rejected(val reason: FailureReason, val status: Int?, val code: String) : VoiceStatus
}

data class VoiceState(
    val phase: VoicePhase = VoicePhase.IDLE,
    val locked: Boolean = false,
    val text: String = "",
    val level: Float = 0f,
    val status: VoiceStatus? = null,
    val card: String? = null
)

class RecordingPlan(
    val recognizer: Recognizer,
    val polisher: Polisher?,
    val streaming: Boolean,
    val inlinePreedit: Boolean,
    val maxBytes: Long?,
    val startCue: Boolean,
    val endCue: Boolean,
    val startVibration: Boolean
)

class VoiceSession(
    private val recorder: Recorder,
    private val target: VoiceTarget,
    private val main: Executor,
    private val scheduler: Scheduler,
    private val converter: TextConverter,
    private val cue: (Cue) -> Unit,
    private val vibrate: () -> Unit,
    private val onChange: (VoiceState) -> Unit
) {
    var state = VoiceState()
        private set

    var microphoneFailed = false
        private set

    private var run: Run? = null
    private var cancelStatusTimer: (() -> Unit)? = null

    fun start(plan: RecordingPlan) {
        cancel()
        microphoneFailed = false
        val current = Run(plan, state.card)
        run = current
        current.recognition = plan.recognizer.open(current.results)
        if (run !== current) return
        current.capture = recorder.start(current.audio)
        if (plan.startCue) cue(Cue.START)
        if (plan.startVibration) vibrate()
        show(state.copy(phase = VoicePhase.RECORDING, card = null))
    }

    fun finish() {
        val current = run ?: return
        if (state.phase == VoicePhase.RECORDING) stopRecording(current)
    }

    fun hold() {
        run?.held = true
    }

    fun letGo() {
        val current = run ?: return
        current.held = false
        val waiting = current.waiting ?: return
        current.waiting = null
        deliver(current, waiting)
    }

    fun lock() {
        if (state.phase == VoicePhase.RECORDING) show(state.copy(locked = true))
    }

    fun cancel() {
        val current = run
        clearStatus()
        if (current == null) return
        val recording = state.phase == VoicePhase.RECORDING
        abandon(current)
        if (recording && current.plan.endCue) cue(Cue.END)
        rest()
    }

    fun keyboardHidden() {
        val current = run ?: return
        if (state.phase == VoicePhase.RECORDING) {
            cancel()
        } else {
            leaveField(current)
        }
    }

    fun keyTyped() {
        val current = run ?: return
        if (current.written == null) return
        val shown = current.written.orEmpty()
        leaveField(current)
        show(state.copy(text = shown))
    }

    fun cursorLeftPreedit() {
        val current = run ?: return
        if (current.written == null) return
        target.keepPreedit()
        current.written = null
        current.inline = false
        current.diverted = true
    }

    fun dismissStatus() = clearStatus()

    fun dismissCard() {
        show(state.copy(card = null))
    }

    fun refuse(problem: VoiceProblem) {
        if (run != null) return
        report(VoiceStatus.Problem(problem))
    }

    fun destroy() {
        cancel()
        show(VoiceState())
    }

    private fun leaveField(current: Run) {
        if (current.written != null) target.dropPreedit()
        current.written = null
        current.inline = false
    }

    private fun stopRecording(current: Run) {
        current.stopTarget = target.current()
        current.capture?.stop()
        if (current.plan.endCue) cue(Cue.END)
        show(state.copy(phase = VoicePhase.RECOGNIZING, locked = false, level = 0f))
    }

    private fun abandon(current: Run) {
        run = null
        current.capture?.stop()
        current.recognition?.cancel()
        current.cancelPolish?.invoke()
        if (current.written != null) target.dropPreedit()
    }

    private fun fail(current: Run, status: VoiceStatus) {
        abandon(current)
        rest()
        report(status)
    }

    private fun rest() {
        show(state.copy(phase = VoicePhase.IDLE, locked = false, text = "", level = 0f))
    }

    private fun hear(current: Run, pcm: ByteArray) {
        val draining = state.phase == VoicePhase.RECOGNIZING && !current.captureDone
        val accepting = state.phase == VoicePhase.RECORDING || draining
        if (!accepting) return
        val limit = current.plan.maxBytes
        if (limit != null && current.bytes >= limit) return
        current.bytes += pcm.size
        current.recognition?.feed(pcm)
        if (state.phase != VoicePhase.RECORDING) return
        show(state.copy(level = loudness(pcm)))
        if (limit != null && current.bytes >= limit) stopRecording(current)
    }

    private fun captureEnded(current: Run, end: CaptureEnd) {
        if (current.captureDone) return
        current.captureDone = true
        if (end == CaptureEnd.FAILED) {
            microphoneFailed = current.bytes == 0L
            if (microphoneFailed) show(state.copy(card = current.earlierCard))
            fail(current, VoiceStatus.Problem(VoiceProblem.CAPTURE_FAILED))
            return
        }
        if (state.phase == VoicePhase.RECORDING) stopRecording(current)
        if (current.bytes < SHORTEST_BYTES) {
            abandon(current)
            rest()
            return
        }
        if (end == CaptureEnd.MUTED) show(state.copy(status = VoiceStatus.Problem(VoiceProblem.MIC_BUSY)))
        current.recognition?.finish()
    }

    private fun hearPartial(current: Run, text: String) {
        val shown = convert(text)
        if (current.inline && target.current() != null) {
            if (target.preedit(shown)) {
                current.written = shown
                return
            }
            current.inline = false
        }
        show(state.copy(text = shown))
    }

    private fun recognised(current: Run, text: String, incomplete: Boolean) {
        if (state.phase == VoicePhase.RECORDING) {
            current.captureDone = true
            stopRecording(current)
        }
        current.incomplete = incomplete
        current.recognition = null
        val polisher = current.plan.polisher
        if (text.isBlank() || polisher == null) {
            deliver(current, text)
            return
        }
        show(state.copy(phase = VoicePhase.POLISHING))
        current.cancelPolish = polisher.polish(text) { polished ->
            main.execute {
                if (run === current) {
                    current.cancelPolish = null
                    deliver(current, polished)
                }
            }
        }
    }

    private fun deliver(current: Run, text: String) {
        if (current.held) {
            current.waiting = text
            return
        }
        run = null
        var card = state.card
        if (text.isBlank()) {
            if (current.written != null) target.dropPreedit()
        } else {
            val result = convert(text)
            val editor = current.stopTarget
            if (!current.diverted && editor != null && target.current() == editor) {
                target.commit(result)
            } else {
                if (current.written != null) target.dropPreedit()
                card = result
            }
        }
        val pending = if (current.incomplete) VoiceStatus.Problem(VoiceProblem.INCOMPLETE) else state.status
        clearStatus()
        show(state.copy(card = card))
        rest()
        if (pending != null) report(pending)
    }

    private fun convert(text: String): String = converter.convert(text)

    private fun report(status: VoiceStatus) {
        clearStatus()
        show(state.copy(status = status))
        val linger = if ((status as? VoiceStatus.Problem)?.problem?.opensSettings == true) {
            LINKED_MILLIS
        } else {
            STATUS_MILLIS
        }
        cancelStatusTimer = scheduler.after(linger) { show(state.copy(status = null)) }
    }

    private fun clearStatus() {
        cancelStatusTimer?.invoke()
        cancelStatusTimer = null
        if (state.status != null) show(state.copy(status = null))
    }

    private fun show(next: VoiceState) {
        if (next == state) return
        state = next
        onChange(next)
    }

    private inner class Run(val plan: RecordingPlan, val earlierCard: String?) {
        var capture: Capture? = null
        var recognition: Recognition? = null
        var cancelPolish: (() -> Unit)? = null
        var bytes = 0L
        var captureDone = false
        var stopTarget: Long? = null
        var inline = plan.inlinePreedit && plan.streaming
        var written: String? = null
        var diverted = false
        var incomplete = false
        var held = false
        var waiting: String? = null

        val audio = object : CaptureSink {
            override fun audio(pcm: ByteArray) = post { hear(this@Run, pcm) }

            override fun ended(end: CaptureEnd) = post { captureEnded(this@Run, end) }
        }

        val results = object : RecognitionSink {
            override fun partial(text: String) = post { hearPartial(this@Run, text) }

            override fun final(text: String, incomplete: Boolean) = post { recognised(this@Run, text, incomplete) }

            override fun failed(status: VoiceStatus) = post { fail(this@Run, status) }
        }

        private fun post(action: () -> Unit) {
            main.execute { if (run === this) action() }
        }
    }

    private companion object {
        const val SHORTEST_BYTES = BYTES_PER_SECOND / 4
        const val STATUS_MILLIS = 1_500L
        const val LINKED_MILLIS = 6_000L
    }
}

private fun loudness(pcm: ByteArray): Float {
    val samples = pcm.size / 2
    if (samples == 0) return 0f
    var sum = 0.0
    for (index in 0 until samples) {
        val sample = (pcm[2 * index].toInt() and 0xFF or (pcm[2 * index + 1].toInt() shl 8)).toShort().toDouble()
        sum += sample * sample
    }
    return (sqrt(sum / samples) / 32768.0).toFloat()
}
