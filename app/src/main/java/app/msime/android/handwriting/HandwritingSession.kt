package app.msime.android.handwriting

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicReference

enum class NoticeAction { DOWNLOAD, IMPORT, REDOWNLOAD, SWITCH_INPUT_METHOD }

sealed interface HandwritingNotice {
    val actions: List<NoticeAction> get() = emptyList()

    data object NoResult : HandwritingNotice
    data object Failed : HandwritingNotice
    data object TooManyStrokes : HandwritingNotice
    data class Downloading(val fraction: Float) : HandwritingNotice

    data class ModelMissing(val download: ModelDownload?) : HandwritingNotice {
        override val actions get() = listOf(
            NoticeAction.DOWNLOAD,
            NoticeAction.IMPORT,
            NoticeAction.SWITCH_INPUT_METHOD
        )
    }

    data object ModelBroken : HandwritingNotice {
        override val actions get() = listOf(NoticeAction.REDOWNLOAD, NoticeAction.SWITCH_INPUT_METHOD)
    }

    data object Unavailable : HandwritingNotice {
        override val actions get() = listOf(NoticeAction.SWITCH_INPUT_METHOD)
    }
}

data class HandwritingState(val strokes: List<Stroke>, val candidates: List<String>, val notice: HandwritingNotice?)

interface HandwritingHost {
    fun commit(text: String)

    fun deleteBeforeCursor()

    fun space()

    fun enter()

    fun punctuation(key: Char)
}

class HandwritingSession(
    private val recognizer: HandwritingRecognizer,
    private val host: HandwritingHost,
    private val language: HandwritingLanguage,
    private val worker: Executor,
    private val main: Executor,
    private val display: (String) -> String = { it },
    private val precedingText: () -> String? = { null }
) {
    var listener: ((HandwritingState) -> Unit)? = null

    var state = HandwritingState(emptyList(), emptyList(), statusNotice())
        private set

    private var version = 0L
    private var recognised = 0L
    private var width = 0f
    private var height = 0f
    private val pending = AtomicReference<Pair<Long, RecognitionRequest>?>(null)

    fun resize(width: Float, height: Float) {
        this.width = width
        this.height = height
    }

    fun addStroke(stroke: Stroke) {
        if (stroke.isEmpty()) return
        inkChanged(state.strokes + listOf(stroke.map { it.within(width, height) }))
    }

    fun backspace() {
        if (state.strokes.isEmpty()) host.deleteBeforeCursor() else inkChanged(state.strokes.dropLast(1))
    }

    fun clear() = inkChanged(emptyList())

    fun refresh() = inkChanged(state.strokes)

    fun select(index: Int) {
        val chosen = state.candidates.getOrNull(index) ?: return
        host.commit(chosen)
        clear()
    }

    fun choose(index: Int) {
        if (recognised == version) select(index)
    }

    fun space() {
        if (state.strokes.isEmpty()) host.space() else choose(0)
    }

    fun enter() {
        if (state.strokes.isEmpty()) host.enter() else choose(0)
    }

    fun punctuation(key: Char) {
        if (state.strokes.isNotEmpty() && (recognised != version || state.candidates.isEmpty())) return
        select(0)
        host.punctuation(key)
    }

    fun close() {
        clear()
        worker.execute { recognizer.release() }
    }

    private fun statusNotice(): HandwritingNotice? = when (val status = recognizer.status(language)) {
        RecognizerStatus.Ready -> null
        RecognizerStatus.ModelMissing -> HandwritingNotice.ModelMissing(recognizer.offer(language))
        RecognizerStatus.ModelBroken -> HandwritingNotice.ModelBroken
        RecognizerStatus.Unavailable -> HandwritingNotice.Unavailable
        is RecognizerStatus.Downloading -> HandwritingNotice.Downloading(status.fraction)
    }

    private fun inkChanged(strokes: List<Stroke>) {
        version++
        val notice = statusNotice()
        val recognisable = notice == null && strokes.isNotEmpty()
        publish(HandwritingState(strokes, if (recognisable) state.candidates else emptyList(), notice))
        if (recognisable) submit(strokes) else pending.set(null)
    }

    private fun submit(strokes: List<Stroke>) {
        val context = if (recognizer.abilities.usesContext) precedingText() else null
        val request = RecognitionRequest(Ink(strokes, width, height), language, context)
        if (pending.getAndSet(version to request) == null) worker.execute(::recognizeLatest)
    }

    private fun recognizeLatest() {
        val (requested, request) = pending.getAndSet(null) ?: return
        val result = try {
            recognizer.recognize(request)
        } catch (e: Exception) {
            Recognition.Failed
        }
        main.execute {
            if (requested != version) return@execute
            recognised = requested
            show(result)
        }
    }

    private fun show(result: Recognition) {
        val candidates = if (result is Recognition.Candidates) {
            orderCandidates(result.texts).map(display).distinct()
        } else {
            emptyList()
        }
        val notice = when (result) {
            is Recognition.Candidates -> if (candidates.isEmpty()) HandwritingNotice.NoResult else null
            Recognition.ModelBroken -> HandwritingNotice.ModelBroken
            Recognition.TooManyStrokes -> HandwritingNotice.TooManyStrokes
            Recognition.Failed -> HandwritingNotice.Failed
        }
        publish(state.copy(candidates = candidates, notice = notice))
    }

    private fun publish(next: HandwritingState) {
        state = next
        listener?.invoke(next)
    }
}
