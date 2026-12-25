package app.msime.android.handwriting

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executor

fun stroke(vararg points: Pair<Int, Int>): Stroke =
    points.mapIndexed { index, (x, y) -> InkPoint(x.toFloat(), y.toFloat(), index.toLong()) }

fun box(left: Int, top: Int, width: Int, height: Int): Stroke =
    stroke(left to top, left + width to top, left + width to top + height, left to top + height, left to top)

fun syntheticModel(vararg classes: Pair<String, Float>): ByteArray {
    val body = ByteArrayOutputStream()
    fun put(size: Int, write: (ByteBuffer) -> Unit) {
        val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        write(buffer)
        body.write(buffer.array())
    }
    put(8) { it.putInt(1).putInt(classes.size) }
    for ((label, bias) in classes) {
        body.write(label.toByteArray().copyOf(16))
        put(20) { it.putFloat(bias).putInt(0).putFloat(0.5f).putInt(-1).putFloat(0f) }
    }
    val header = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN)
    header.putInt(0x0ef71821 xor (body.size() + 4))
    return header.array() + body.toByteArray()
}

class QueuedExecutor : Executor {
    private val queue = ArrayDeque<Runnable>()

    override fun execute(command: Runnable) {
        queue.add(command)
    }

    fun runNext() = queue.removeFirst().run()

    fun runAll() {
        while (queue.isNotEmpty()) runNext()
    }
}

class FakeRecognizer(var answer: (RecognitionRequest) -> Recognition = { Recognition.Candidates(listOf("中", "国")) }) :
    HandwritingRecognizer {
    var current: RecognizerStatus = RecognizerStatus.Ready
    val requests = mutableListOf<RecognitionRequest>()
    var released = 0
    override var abilities =
        RecognizerAbilities(setOf(HandwritingLanguage.SIMPLIFIED), wholeLine = true, usesContext = false)

    override fun status(language: HandwritingLanguage) = current

    override fun recognize(request: RecognitionRequest): Recognition {
        requests.add(request)
        return answer(request)
    }

    override fun release() {
        released++
    }
}

class RecordingHost : HandwritingHost {
    val actions = mutableListOf<String>()

    override fun commit(text: String) {
        actions.add("commit $text")
    }

    override fun deleteBeforeCursor() {
        actions.add("delete")
    }

    override fun space() {
        actions.add("space")
    }

    override fun enter() {
        actions.add("enter")
    }

    override fun punctuation(key: Char) {
        actions.add("punctuation $key")
    }
}
