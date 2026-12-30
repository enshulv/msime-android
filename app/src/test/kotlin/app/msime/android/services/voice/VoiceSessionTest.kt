package app.msime.android.services.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSessionTest {
    private val voice = SessionHarness()
    private val session = voice.session

    @Test
    fun aTapStartsRecordingAndASecondFinishesIt() {
        voice.start()
        assertEquals(VoicePhase.RECORDING, voice.state.phase)
        voice.recorder.speak(1.0)
        session.finish()
        assertEquals(VoicePhase.RECOGNIZING, voice.state.phase)
        assertTrue(voice.recorder.last.stopped)
        assertFalse(voice.recognizer.last.finished)
        voice.recorder.speak(0.1)
        voice.recorder.end()
        assertTrue(voice.recognizer.last.finished)
        assertEquals(BYTES_PER_SECOND * 11L / 10, voice.recognizer.last.fed)
        voice.recognizer.last.sink.final("今天开会", false)
        assertEquals(listOf("今天开会"), voice.target.committed)
        assertEquals(VoicePhase.IDLE, voice.state.phase)
        assertNull(voice.state.status)
    }

    @Test
    fun cancelWorksInEveryBusyPhaseAndNothingIsCommitted() {
        voice.start()
        session.cancel()
        assertTrue(voice.recorder.last.stopped)
        assertTrue(voice.recognizer.last.cancelled)
        voice.recognizer.last.sink.final("甲", false)

        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        session.cancel()
        voice.recorder.end()
        voice.recognizer.last.sink.final("乙", false)

        voice.start(polish = true)
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("丙", false)
        assertEquals(VoicePhase.POLISHING, voice.state.phase)
        session.cancel()
        assertTrue(voice.polisher.cancelled)
        voice.polisher.done("丙。")

        assertEquals(emptyList<String>(), voice.target.committed)
        assertNull(voice.state.card)
        assertEquals(VoicePhase.IDLE, voice.state.phase)
    }

    @Test
    fun aNewRecordingDiscardsTheOneStillBeingRecognised() {
        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        val old = voice.recognizer.last
        voice.start()
        assertTrue(old.cancelled)
        old.sink.final("旧的", false)
        old.sink.failed(VoiceStatus.Failed("旧的错误"))
        assertEquals(VoicePhase.RECORDING, voice.state.phase)
        assertNull(voice.state.status)
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("新的", false)
        assertEquals(listOf("新的"), voice.target.committed)
    }

    @Test
    fun lessThanAQuarterSecondCountsAsSilence() {
        voice.start()
        voice.recorder.speak(0.2)
        session.finish()
        voice.recorder.end()
        assertFalse(voice.recognizer.last.finished)
        assertTrue(voice.recognizer.last.cancelled)
        assertEquals(VoicePhase.IDLE, voice.state.phase)
        assertNull(voice.state.status)
    }

    @Test
    fun aQuarterSecondIsSpeech() {
        voice.start()
        voice.recorder.speak(0.25)
        session.finish()
        voice.recorder.end()
        assertTrue(voice.recognizer.last.finished)
    }

    @Test
    fun theLengthLimitFinishesByItself() {
        voice.start(maxSeconds = 2)
        voice.recorder.speak(1.0)
        assertEquals(VoicePhase.RECORDING, voice.state.phase)
        voice.recorder.speak(1.0)
        assertEquals(VoicePhase.RECOGNIZING, voice.state.phase)
        voice.recorder.speak(1.0)
        voice.recorder.end()
        assertTrue(voice.recognizer.last.finished)
        assertEquals(2L * BYTES_PER_SECOND, voice.recognizer.last.fed)
    }

    @Test
    fun anEmptyResultCommitsNothingAndSaysNothing() {
        voice.dictate("  ")
        assertEquals(emptyList<String>(), voice.target.committed)
        assertNull(voice.state.status)
        assertNull(voice.state.card)
    }

    @Test
    fun aDifferentEditorGetsACardInsteadOfText() {
        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.target.editor = 2L
        voice.recognizer.last.sink.final("会议改到三点", false)
        assertEquals(emptyList<String>(), voice.target.committed)
        assertEquals("会议改到三点", voice.state.card)
    }

    @Test
    fun theTargetIsTheEditorWhereRecordingEnded() {
        voice.start()
        voice.recorder.speak(1.0)
        voice.target.editor = 7L
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("好", false)
        assertEquals(listOf("好"), voice.target.committed)
    }

    @Test
    fun noEditorGivesACardThatTheNextRecordingClears() {
        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.target.editor = null
        voice.recognizer.last.sink.final("好", false)
        assertEquals("好", voice.state.card)
        voice.target.editor = 3L
        voice.start()
        assertNull(voice.state.card)
    }

    @Test
    fun aMicrophoneThatCannotBeOpenedKeepsTheEarlierCard() {
        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.target.editor = null
        voice.recognizer.last.sink.final("好", false)
        voice.start()
        voice.recorder.end(CaptureEnd.FAILED)
        assertEquals("好", voice.state.card)
    }

    @Test
    fun theCardCanBeClosed() {
        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.target.editor = null
        voice.recognizer.last.sink.final("好", false)
        session.dismissCard()
        assertNull(voice.state.card)
    }

    @Test
    fun hidingTheKeyboardCancelsARecordingButNotARecognition() {
        voice.start(streaming = true)
        voice.recognizer.last.sink.partial("今天")
        session.keyboardHidden()
        assertEquals(VoicePhase.IDLE, voice.state.phase)
        assertNull(voice.target.composing)

        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        session.keyboardHidden()
        assertEquals(VoicePhase.RECOGNIZING, voice.state.phase)
        voice.target.editor = null
        voice.recognizer.last.sink.final("好", false)
        assertEquals("好", voice.state.card)
    }

    @Test
    fun aRecognitionFailureShowsItsReasonForAMoment() {
        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.failed(VoiceStatus.Failed("invalid key"))
        assertEquals(VoiceStatus.Failed("invalid key"), voice.state.status)
        assertEquals(VoicePhase.IDLE, voice.state.phase)
        voice.scheduler.advance(1199)
        assertEquals(VoiceStatus.Failed("invalid key"), voice.state.status)
        voice.scheduler.advance(5000)
        assertNull(voice.state.status)
    }

    @Test
    fun anOldStatusTimerDoesNotClearTheNextFailure() {
        voice.start()
        voice.recognizer.last.sink.failed(VoiceStatus.Failed("一"))
        voice.scheduler.advance(1000)
        voice.start()
        voice.recognizer.last.sink.failed(VoiceStatus.Failed("二"))
        voice.scheduler.advance(600)
        assertEquals(VoiceStatus.Failed("二"), voice.state.status)
    }

    @Test
    fun aMicrophoneThatCannotBeOpenedIsReported() {
        voice.start()
        voice.recorder.end(CaptureEnd.FAILED)
        assertEquals(VoicePhase.IDLE, voice.state.phase)
        assertEquals(VoiceStatus.Problem(VoiceProblem.CAPTURE_FAILED), voice.state.status)
        assertTrue(voice.recognizer.runs.all { it.cancelled })
    }

    @Test
    fun aCaptureErrorThrowsTheRecordingAway() {
        voice.start(streaming = true)
        voice.recorder.speak(1.0)
        voice.recognizer.last.sink.partial("今天")
        voice.recorder.end(CaptureEnd.FAILED)
        assertTrue(voice.recognizer.last.cancelled)
        assertNull(voice.target.composing)
        assertEquals(VoiceStatus.Problem(VoiceProblem.CAPTURE_FAILED), voice.state.status)
        assertEquals(emptyList<String>(), voice.target.committed)
    }

    @Test
    fun beingMutedEndsTheRecordingAndKeepsWhatWasHeard() {
        voice.start()
        voice.recorder.speak(1.0)
        voice.recorder.end(CaptureEnd.MUTED)
        assertEquals(VoicePhase.RECOGNIZING, voice.state.phase)
        assertEquals(VoiceStatus.Problem(VoiceProblem.MIC_BUSY), voice.state.status)
        assertTrue(voice.recognizer.last.finished)
        voice.recognizer.last.sink.final("好", false)
        assertEquals(listOf("好"), voice.target.committed)
        assertEquals(VoiceStatus.Problem(VoiceProblem.MIC_BUSY), voice.state.status)
    }

    @Test
    fun inlinePreeditShowsEachPartialThenTheFinalTextReplacesIt() {
        voice.start(streaming = true)
        voice.recognizer.last.sink.partial("今天天气")
        assertEquals("今天天气", voice.target.composing)
        assertEquals("", voice.state.text)
        voice.recognizer.last.sink.partial("今天天气很好")
        assertEquals("今天天气很好", voice.target.composing)
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("今天天气很好。", false)
        assertEquals(listOf("今天天气很好。"), voice.target.committed)
        assertNull(voice.target.composing)
    }

    @Test
    fun withInlinePreeditOffThePanelShowsTheText() {
        voice.start(streaming = true, inline = false)
        voice.recognizer.last.sink.partial("今天")
        assertNull(voice.target.composing)
        assertEquals("今天", voice.state.text)
    }

    @Test
    fun anEditorWithoutComposingTextFallsBackToThePanel() {
        voice.target.composingAccepted = false
        voice.start(streaming = true)
        voice.recognizer.last.sink.partial("今天")
        assertEquals("今天", voice.state.text)
    }

    @Test
    fun cancellingRemovesThePreedit() {
        voice.start(streaming = true)
        voice.recognizer.last.sink.partial("今天")
        session.cancel()
        assertNull(voice.target.composing)
    }

    @Test
    fun anEmptyFinalResultRemovesThePreedit() {
        voice.start(streaming = true)
        voice.recorder.speak(1.0)
        voice.recognizer.last.sink.partial("嗯")
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("", false)
        assertNull(voice.target.composing)
        assertEquals(emptyList<String>(), voice.target.committed)
    }

    @Test
    fun thePreeditStaysWhilePolishingAndIsThenReplaced() {
        voice.start(streaming = true, polish = true)
        voice.recorder.speak(1.0)
        voice.recognizer.last.sink.partial("嗯今天开会")
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("嗯今天开会", false)
        assertEquals("嗯今天开会", voice.target.composing)
        assertEquals(listOf("嗯今天开会"), voice.polisher.asked)
        voice.polisher.done("今天开会。")
        assertEquals(listOf("今天开会。"), voice.target.committed)
    }

    @Test
    fun aCursorMovedAwayKeepsTheTextAndPutsTheResultOnACard() {
        voice.start(streaming = true)
        voice.recorder.speak(1.0)
        voice.recognizer.last.sink.partial("今天")
        session.cursorLeftPreedit()
        voice.recognizer.last.sink.partial("今天天气")
        assertEquals(listOf("今天"), voice.target.kept)
        assertNull(voice.target.composing)
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("今天天气", false)
        assertEquals(emptyList<String>(), voice.target.committed)
        assertEquals("今天天气", voice.state.card)
    }

    @Test
    fun aTypedCharacterMovesTheTextToThePanelAndRecordingGoesOn() {
        voice.start(streaming = true)
        voice.recognizer.last.sink.partial("今天")
        session.keyTyped()
        assertNull(voice.target.composing)
        assertEquals("今天", voice.state.text)
        voice.recognizer.last.sink.partial("今天好")
        assertNull(voice.target.composing)
        assertEquals("今天好", voice.state.text)
        assertEquals(VoicePhase.RECORDING, voice.state.phase)
    }

    @Test
    fun aDroppedStreamWhileRecordingKeepsTheTextAndSaysItMayBeIncomplete() {
        voice.start(streaming = true)
        voice.recorder.speak(1.0)
        voice.recognizer.last.sink.final("前半句", true)
        assertTrue(voice.recorder.last.stopped)
        assertEquals(listOf("前半句"), voice.target.committed)
        assertEquals(VoiceStatus.Problem(VoiceProblem.INCOMPLETE), voice.state.status)
        assertEquals(VoicePhase.IDLE, voice.state.phase)
    }

    @Test
    fun traditionalModeConvertsPreeditCardAndCommittedText() {
        voice.traditional = true
        voice.start(streaming = true)
        voice.recorder.speak(1.0)
        voice.recognizer.last.sink.partial("软件")
        assertEquals("軟件", voice.target.composing)
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("软件开发", false)
        assertEquals(listOf("軟件開发"), voice.target.committed)
    }

    @Test
    fun polishingSeesTheUnconvertedTextAndConversionComesAfter() {
        voice.traditional = true
        voice.start(polish = true)
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        voice.recognizer.last.sink.final("软件", false)
        assertEquals(listOf("软件"), voice.polisher.asked)
        voice.polisher.done("软件。")
        assertEquals(listOf("軟件。"), voice.target.committed)
    }

    @Test
    fun cuesSoundAtStartEndAndCancel() {
        voice.dictate("好")
        assertEquals(listOf(Cue.START, Cue.END), voice.cues)
        voice.cues.clear()
        voice.start()
        session.cancel()
        assertEquals(listOf(Cue.START, Cue.END), voice.cues)
    }

    @Test
    fun eachCueCanBeSwitchedOff() {
        voice.start(startCue = false)
        session.cancel()
        voice.start(endCue = false)
        session.cancel()
        assertEquals(listOf(Cue.END, Cue.START), voice.cues)
    }

    @Test
    fun aStartedRecordingVibratesOnceAndEndingOrCancellingItDoesNot() {
        voice.dictate("好")
        assertEquals(1, voice.vibrations)
        voice.start(startCue = false)
        session.lock()
        session.cancel()
        assertEquals(2, voice.vibrations)
    }

    @Test
    fun theStartVibrationHasItsOwnSwitch() {
        voice.start(startVibration = false)
        assertEquals(listOf(Cue.START), voice.cues)
        assertEquals(0, voice.vibrations)
    }

    @Test
    fun whileHeldTheTextWaitsForTheFingerToLift() {
        voice.start()
        session.hold()
        voice.recorder.speak(1.0)
        voice.recorder.end()
        voice.recognizer.last.sink.final("好", false)
        assertEquals(emptyList<String>(), voice.target.committed)
        session.letGo()
        assertEquals(listOf("好"), voice.target.committed)
    }

    @Test
    fun cancellingAHeldRecordingThatAlreadyHasItsTextCommitsNothing() {
        voice.start()
        session.hold()
        voice.recorder.speak(1.0)
        voice.recognizer.last.sink.final("好", false)
        session.cancel()
        session.letGo()
        assertEquals(emptyList<String>(), voice.target.committed)
        assertEquals(VoicePhase.IDLE, voice.state.phase)
    }

    @Test
    fun lockingOnlyAppliesToARecording() {
        session.lock()
        assertFalse(voice.state.locked)
        voice.start()
        session.lock()
        assertTrue(voice.state.locked)
        session.cancel()
        assertFalse(voice.state.locked)
    }

    @Test
    fun theLevelFollowsTheLoudnessOfTheAudio() {
        voice.start()
        voice.recorder.speak(0.1, sample = 0)
        assertEquals(0f, voice.state.level, 0f)
        voice.recorder.speak(0.1, sample = 16384)
        assertEquals(0.5f, voice.state.level, 0.01f)
    }

    @Test
    fun destroyingCancelsAndForgets() {
        voice.start()
        voice.recorder.speak(1.0)
        session.finish()
        voice.recorder.end()
        session.destroy()
        assertTrue(voice.recognizer.last.cancelled)
        voice.recognizer.last.sink.final("好", false)
        assertEquals(emptyList<String>(), voice.target.committed)
        assertNull(voice.state.card)
    }
}
