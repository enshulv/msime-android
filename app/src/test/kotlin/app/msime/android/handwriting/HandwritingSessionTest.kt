package app.msime.android.handwriting

import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingSessionTest {
    private val recognizer = FakeRecognizer()
    private val host = RecordingHost()
    private val direct = Executor { it.run() }

    private fun session(
        worker: Executor = direct,
        main: Executor = direct,
        display: (String) -> String = { it },
        precedingText: () -> String? = { "前文" }
    ) = HandwritingSession(
        recognizer,
        host,
        HandwritingLanguage.SIMPLIFIED,
        worker,
        main,
        display,
        precedingText
    ).also { it.resize(300f, 200f) }

    private val dash = stroke(10 to 10, 100 to 10)

    @Test
    fun everyLiftedStrokeIsRecognisedWithAllTheInk() {
        val session = session()
        session.addStroke(dash)
        session.addStroke(dash)
        assertEquals(listOf(1, 2), recognizer.requests.map { it.ink.strokes.size })
        assertEquals(300f, recognizer.requests.last().ink.width)
        assertEquals(listOf("中", "国"), session.state.candidates)
    }

    @Test
    fun anEmptyStrokeIsIgnoredAndASinglePointCounts() {
        val session = session()
        session.addStroke(emptyList())
        assertEquals(0, recognizer.requests.size)
        session.addStroke(stroke(5 to 5))
        assertEquals(1, session.state.strokes.size)
    }

    @Test
    fun pointsOutsideTheCanvasAreClampedToItsEdge() {
        val session = session()
        session.addStroke(stroke(-20 to -1, 900 to 700))
        val points = session.state.strokes.single()
        assertEquals(listOf(0f to 0f, 300f to 200f), points.map { it.x to it.y })
    }

    @Test
    fun choosingACandidateCommitsItAndClearsTheCanvas() {
        val session = session()
        session.addStroke(dash)
        session.select(1)
        assertEquals(listOf("commit 国"), host.actions)
        assertTrue(session.state.strokes.isEmpty())
        assertTrue(session.state.candidates.isEmpty())
    }

    @Test
    fun aChoiceOutsideTheListDoesNothing() {
        val session = session()
        session.addStroke(dash)
        session.select(2)
        session.select(-1)
        assertTrue(host.actions.isEmpty())
        assertEquals(1, session.state.strokes.size)
    }

    @Test
    fun backspaceRemovesOneStrokeAtATimeThenDeletesText() {
        val session = session()
        repeat(3) { session.addStroke(dash) }
        session.backspace()
        assertEquals(2, recognizer.requests.last().ink.strokes.size)
        session.backspace()
        session.backspace()
        assertTrue(session.state.candidates.isEmpty())
        assertEquals(5, recognizer.requests.size)
        assertTrue(host.actions.isEmpty())
        session.backspace()
        assertEquals(listOf("delete"), host.actions)
    }

    @Test
    fun clearDropsTheInkAndLeavesTheTextAlone() {
        val session = session()
        session.addStroke(dash)
        session.clear()
        assertTrue(session.state.strokes.isEmpty())
        assertTrue(session.state.candidates.isEmpty())
        assertTrue(host.actions.isEmpty())
    }

    @Test
    fun spaceAndEnterCommitTheFirstCandidateOrPassThrough() {
        val session = session()
        session.space()
        session.enter()
        session.addStroke(dash)
        session.space()
        session.addStroke(dash)
        session.enter()
        assertEquals(listOf("space", "enter", "commit 中", "commit 中"), host.actions)
    }

    @Test
    fun punctuationFollowsTheFirstCandidate() {
        val session = session()
        session.punctuation(',')
        session.addStroke(dash)
        session.punctuation('.')
        assertEquals(listOf("punctuation ,", "commit 中", "punctuation ."), host.actions)
    }

    @Test
    fun spaceWithInkButNoCandidateYetDoesNothing() {
        val worker = QueuedExecutor()
        val session = session(worker = worker)
        session.addStroke(dash)
        session.space()
        session.enter()
        assertTrue(host.actions.isEmpty())
        assertEquals(1, session.state.strokes.size)
    }

    @Test
    fun punctuationWithInkButNoCandidateYetDoesNothing() {
        val worker = QueuedExecutor()
        val session = session(worker = worker)
        session.addStroke(dash)
        session.punctuation(',')
        assertTrue(host.actions.isEmpty())
        assertEquals(1, session.state.strokes.size)
    }

    @Test
    fun keysPressedBeforeTheNewStrokeIsRecognisedCommitNothingFromTheOldOne() {
        val worker = QueuedExecutor()
        val session = session(worker = worker)
        recognizer.answer = { Recognition.Candidates(listOf("笔${it.ink.strokes.size}")) }
        session.addStroke(dash)
        worker.runAll()
        session.addStroke(dash)

        session.space()
        session.enter()
        session.punctuation(',')
        session.choose(0)

        assertTrue(host.actions.toString(), host.actions.isEmpty())
        assertEquals(2, session.state.strokes.size)
        worker.runAll()
        session.space()
        assertEquals(listOf("commit 笔2"), host.actions)
    }

    @Test
    fun aResultForOlderInkIsDropped() {
        val main = QueuedExecutor()
        val session = session(main = main)
        recognizer.answer = { Recognition.Candidates(listOf("笔${it.ink.strokes.size}")) }
        session.addStroke(dash)
        session.addStroke(dash)
        main.runNext()
        assertTrue(session.state.candidates.isEmpty())
        main.runNext()
        assertEquals(listOf("笔2"), session.state.candidates)
    }

    @Test
    fun aResultArrivingAfterClearDoesNotComeBack() {
        val main = QueuedExecutor()
        val session = session(main = main)
        session.addStroke(dash)
        session.clear()
        main.runAll()
        assertTrue(session.state.candidates.isEmpty())
    }

    @Test
    fun aSlowRecogniserOnlySeesTheLatestInk() {
        val worker = QueuedExecutor()
        val session = session(worker = worker)
        repeat(4) { session.addStroke(dash) }
        worker.runAll()
        assertEquals(listOf(4), recognizer.requests.map { it.ink.strokes.size })
    }

    @Test
    fun closingDiscardsTheInkAndReleasesTheModelOnTheWorker() {
        val worker = QueuedExecutor()
        val session = session(worker = worker)
        session.addStroke(dash)
        session.close()
        assertTrue(session.state.strokes.isEmpty())
        assertEquals(0, recognizer.released)
        worker.runAll()
        assertEquals(1, recognizer.released)
        assertEquals(0, recognizer.requests.size)
    }

    @Test
    fun candidatesAreShownAndCommittedConvertedWithoutRepeats() {
        recognizer.answer = { Recognition.Candidates(listOf("软", "軟", "件")) }
        val session = session(display = { it.replace("软", "軟") })
        session.addStroke(dash)
        assertEquals(listOf("軟", "件"), session.state.candidates)
        session.space()
        assertEquals(listOf("commit 軟"), host.actions)
    }

    @Test
    fun contextIsOnlyHandedToARecogniserThatUsesIt() {
        session().addStroke(dash)
        assertNull(recognizer.requests.last().precedingText)
        recognizer.abilities = recognizer.abilities.copy(usesContext = true)
        session().addStroke(dash)
        assertEquals("前文", recognizer.requests.last().precedingText)
        session(precedingText = { null }).addStroke(dash)
        assertNull(recognizer.requests.last().precedingText)
    }

    @Test
    fun anEmptyAnswerSaysNothingWasRecognised() {
        recognizer.answer = { Recognition.Candidates(listOf("", "")) }
        val session = session()
        session.addStroke(dash)
        assertEquals(HandwritingNotice.NoResult, session.state.notice)
        session.clear()
        assertNull(session.state.notice)
    }

    @Test
    fun failuresKeepTheInkAndTheNextStrokeTriesAgain() {
        var fail = true
        recognizer.answer = { if (fail) throw IllegalStateException() else Recognition.Candidates(listOf("中")) }
        val session = session()
        session.addStroke(dash)
        assertEquals(HandwritingNotice.Failed, session.state.notice)
        assertEquals(1, session.state.strokes.size)
        fail = false
        session.addStroke(dash)
        assertNull(session.state.notice)
        assertEquals(listOf("中"), session.state.candidates)
    }

    @Test
    fun recogniserErrorsBecomeTheirNotices() {
        val cases = mapOf(
            Recognition.Failed to HandwritingNotice.Failed,
            Recognition.ModelBroken to HandwritingNotice.ModelBroken,
            Recognition.TooManyStrokes to HandwritingNotice.TooManyStrokes
        )
        for ((answer, notice) in cases) {
            recognizer.answer = { answer }
            val session = session()
            session.addStroke(dash)
            assertEquals(notice, session.state.notice)
        }
    }

    @Test
    fun aRecogniserThatIsNotReadyIsNotAskedAndSaysWhy() {
        val cases = mapOf(
            RecognizerStatus.ModelMissing to HandwritingNotice.ModelMissing(null),
            RecognizerStatus.ModelBroken to HandwritingNotice.ModelBroken,
            RecognizerStatus.Unavailable to HandwritingNotice.Unavailable,
            RecognizerStatus.Downloading(0.5f) to HandwritingNotice.Downloading(0.5f)
        )
        for ((status, notice) in cases) {
            recognizer.current = status
            val session = session()
            assertEquals(notice, session.state.notice)
            session.addStroke(dash)
            assertEquals(notice, session.state.notice)
            assertTrue(recognizer.requests.isEmpty())
        }
    }

    @Test
    fun refreshingAfterTheModelArrivesRecognisesTheWaitingInk() {
        recognizer.current = RecognizerStatus.ModelMissing
        val session = session()
        session.addStroke(dash)
        recognizer.current = RecognizerStatus.Ready
        session.refresh()
        assertNull(session.state.notice)
        assertEquals(listOf("中", "国"), session.state.candidates)
    }

    @Test
    fun everyChangeIsReported() {
        val seen = mutableListOf<Int>()
        val session = session()
        session.listener = { seen.add(it.candidates.size) }
        session.addStroke(dash)
        session.clear()
        assertEquals(listOf(0, 2, 0), seen)
    }

    @Test
    fun externalKeysChooseCandidatesOrLeaveThePanel() {
        assertEquals(HandwritingKey.Close, handwritingKey(ESCAPE, candidates = 3))
        assertEquals(HandwritingKey.Choose(0), handwritingKey('1', candidates = 3))
        assertEquals(HandwritingKey.Choose(2), handwritingKey('3', candidates = 3))
        assertEquals(HandwritingKey.CloseAndType, handwritingKey('4', candidates = 3))
        assertEquals(HandwritingKey.CloseAndType, handwritingKey('0', candidates = 3))
        assertEquals(HandwritingKey.CloseAndType, handwritingKey('a', candidates = 3))
    }
}
