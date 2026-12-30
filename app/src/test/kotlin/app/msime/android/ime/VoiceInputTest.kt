package app.msime.android.ime

import app.msime.android.R
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.SecretCipher
import app.msime.android.net.Harness
import app.msime.android.net.save
import app.msime.android.panels.MicZone
import app.msime.android.services.voice.BYTES_PER_SECOND
import app.msime.android.services.voice.FakeRecorder
import app.msime.android.services.voice.FakeScheduler
import app.msime.android.services.voice.FakeTarget
import app.msime.android.services.voice.VoicePhase
import app.msime.android.services.voice.VoiceProblem
import app.msime.android.services.voice.VoiceServices
import app.msime.android.services.voice.VoiceSession
import app.msime.android.services.voice.VoiceState
import app.msime.android.services.voice.VoiceStatus
import app.msime.android.services.voice.problemText
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.PolishProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.VoiceSettings
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoiceInputTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val net = Harness()
    private val settings = VoiceSettings(net.settings)
    private val recorder = FakeRecorder()
    private val queued = mutableListOf<Runnable>()
    private val plain = object : SecretCipher {
        override fun seal(plain: ByteArray, context: ByteArray) = plain.copyOf()

        override fun open(sealed: ByteArray, context: ByteArray) = sealed.copyOf()
    }
    private val credentials by lazy { CredentialStore(File(folder.root, "c"), plain) }
    private val services by lazy {
        VoiceServices(settings, credentials, net.client, Executor { queued.add(it) }, FakeScheduler())
    }
    private val session = VoiceSession(
        recorder,
        FakeTarget(),
        Executor { it.run() },
        FakeScheduler(),
        { it },
        {},
        {},
        {}
    )
    private var facts = EditorFacts(password = false, noLearning = false, composing = false)
    private var granted = true
    private var consented = true
    private var asked = 0
    private var setups = 0
    private val voice by lazy {
        VoiceInput(settings, services, session, { facts }, { granted }, { asked++ }, { setups++ }, { consented })
    }

    private fun switchOn() {
        net.settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, true)
        settings.setAsrProvider(AsrProvider.OPENAI)
        credentials.save(SecretKeys.VoiceInputAsrTokenOpenai.KEY, "k", AsrProvider.OPENAI.endpoint)
    }

    private val phase get() = session.state.phase

    @Test
    fun nothingHappensWhileVoiceIsOff() {
        net.settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, false)
        assertFalse(voice.micVisible)
        voice.micTapped()
        assertEquals(VoicePhase.IDLE, phase)
        assertNull(session.state.status)
        assertEquals(0, asked)
        assertEquals(0, setups)
    }

    @Test
    fun aSwitchNobodyHasSetOffersTheMicrophoneAndATapOnlyExplainsAndLeadsToItsSettings() {
        assertTrue(voice.micVisible)
        voice.micTapped()
        voice.micHeld()
        voice.micReleased(MicZone.NONE)
        assertEquals(VoiceStatus.Problem(VoiceProblem.NOT_SET_UP), session.state.status)
        assertEquals(0, setups)
        voice.followHint()
        assertEquals(1, setups)
        assertEquals(0, asked)
        assertEquals(VoicePhase.IDLE, phase)
        assertTrue(recorder.captures.isEmpty())
        assertNull(session.state.status)
    }

    @Test
    fun aPasswordFieldOrACompositionWithholdsTheUnsetMicrophone() {
        for (held in listOf(
            EditorFacts(password = true, noLearning = false, composing = false),
            EditorFacts(password = false, noLearning = false, composing = true)
        )) {
            facts = held
            assertFalse(voice.micVisible)
            voice.micTapped()
        }
        assertEquals(0, setups)
    }

    @Test
    fun aTapStartsAndASecondTapFinishes() {
        switchOn()
        assertTrue(voice.micVisible)
        voice.micTapped()
        assertEquals(VoicePhase.RECORDING, phase)
        voice.micTapped()
        assertEquals(VoicePhase.RECOGNIZING, phase)
        voice.micTapped()
        assertEquals(VoicePhase.RECORDING, phase)
        assertEquals(2, recorder.captures.size)
    }

    @Test
    fun aMissingPermissionIsSaidAndItsButtonStartsTheFlowAndRecordsNothing() {
        switchOn()
        granted = false
        voice.micTapped()
        assertEquals(VoiceStatus.Problem(VoiceProblem.PERMISSION_MISSING), session.state.status)
        assertEquals(0, asked)
        voice.followHint()
        assertEquals(1, asked)
        assertEquals(VoicePhase.IDLE, phase)
        assertTrue(recorder.captures.isEmpty())
    }

    @Test
    fun aMissingKeyIsReportedWithoutOpeningTheMicrophone() {
        switchOn()
        credentials.clear(SecretKeys.VoiceInputAsrTokenOpenai.KEY)
        voice.micTapped()
        assertEquals(VoiceStatus.Problem(VoiceProblem.TOKEN_MISSING), session.state.status)
        assertTrue(recorder.captures.isEmpty())
    }

    @Test
    fun theLocalProviderAsksForAnotherChoiceForNow() {
        net.settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, true)
        voice.micTapped()
        assertEquals(VoiceStatus.Problem(VoiceProblem.LOCAL_UNAVAILABLE), session.state.status)
    }

    @Test
    fun releasingAHoldFinishesLocksOrCancels() {
        switchOn()
        voice.micHeld()
        voice.micReleased(MicZone.NONE)
        assertEquals(VoicePhase.RECOGNIZING, phase)

        voice.micHeld()
        voice.micReleased(MicZone.LOCK)
        assertEquals(VoicePhase.RECORDING, phase)
        assertTrue(session.state.locked)
        voice.micTapped()
        assertEquals(VoicePhase.RECOGNIZING, phase)

        voice.micHeld()
        voice.micReleased(MicZone.CANCEL)
        assertEquals(VoicePhase.IDLE, phase)
    }

    @Test
    fun withLockingOffSlidingUpJustFinishes() {
        switchOn()
        net.settings.setBool(SettingKeys.VoiceInputHotkeyHoldSpaceLock.STORAGE, false)
        voice.micHeld()
        voice.micReleased(MicZone.LOCK)
        assertEquals(VoicePhase.RECOGNIZING, phase)
    }

    @Test
    fun releasingWhatNeverStartedDoesNothing() {
        switchOn()
        granted = false
        voice.micHeld()
        voice.micReleased(MicZone.NONE)
        assertEquals(VoicePhase.IDLE, phase)
    }

    @Test
    fun switchingVoiceOffCancelsTheRecording() {
        switchOn()
        voice.micTapped()
        net.settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, false)
        voice.settingsChanged()
        assertEquals(VoicePhase.IDLE, phase)
        assertTrue(recorder.last.stopped)
    }

    @Test
    fun theBackKeyIsTakenOnlyWhileRecording() {
        switchOn()
        assertFalse(voice.backPressed())
        voice.micTapped()
        assertTrue(voice.backPressed())
        assertEquals(VoicePhase.IDLE, phase)
    }

    @Test
    fun thePlanFollowsTheSettings() {
        switchOn()
        val whole = services.plan(allowPolish = true)
        assertFalse(whole.streaming)
        assertEquals(600L * BYTES_PER_SECOND, whole.maxBytes)
        assertNull(whole.polisher)

        net.settings.setBool(SettingKeys.VoiceInputPolishText.STORAGE, true)
        assertNull(services.plan(allowPolish = true).polisher)
        credentials.save(SecretKeys.VoiceInputPolishTokenDeepseek.KEY, "p", PolishProvider.DEEPSEEK.endpoint)
        assertNotNull(services.plan(allowPolish = true).polisher)
        assertNull(services.plan(allowPolish = false).polisher)

        net.settings.setBool(SettingKeys.VoiceInputStartSound.STORAGE, false)
        net.settings.setBool(SettingKeys.VoiceInputStreamInlinePreedit.STORAGE, false)
        settings.setAsrProvider(AsrProvider.DOUBAO)
        val stream = services.plan(allowPolish = true)
        assertTrue(stream.streaming)
        assertNull(stream.maxBytes)
        assertFalse(stream.startCue)
        assertTrue(stream.endCue)
        assertFalse(stream.inlinePreedit)
    }

    @Test
    fun eachProviderHasItsOwnKey() {
        for (provider in AsrProvider.values().filter { it.cloud }) {
            settings.setAsrProvider(provider)
            assertFalse(provider.id, services.hasToken())
            credentials.save("voice_input.asr_token_${provider.id}", "k", "https://example.org")
            assertTrue(provider.id, services.hasToken())
        }
    }

    @Test
    fun thePanelShowsEachPhaseAndTheCard() {
        fun model(state: VoiceState, holding: Boolean = false) = voicePanelModel(state, holding, true) { "s$it" }
        assertNull(model(VoiceState()))
        assertNull(model(VoiceState(card = "x")))
        val recording = requireNotNull(model(VoiceState(VoicePhase.RECORDING, text = "今", level = 0.5f)))
        assertEquals("s${R.string.voice_listening}", recording.status)
        assertEquals("今", recording.text)
        assertTrue(recording.showDone && recording.showCancel && !recording.showSettings)
        assertTrue(requireNotNull(model(VoiceState(VoicePhase.RECORDING), holding = true)).holding)
        val recognizing = requireNotNull(model(VoiceState(VoicePhase.RECOGNIZING)))
        assertEquals("s${R.string.voice_recognizing}", recognizing.status)
        assertTrue(recognizing.showCancel && !recognizing.showDone)
        assertEquals("s${R.string.voice_polishing}", model(VoiceState(VoicePhase.POLISHING))?.status)
        val failed = requireNotNull(model(VoiceState(status = VoiceStatus.Failed("bad key"))))
        assertEquals("bad key", failed.status)
        assertFalse(failed.showCancel)
        val fixable = requireNotNull(model(VoiceState(status = VoiceStatus.Problem(VoiceProblem.TOKEN_MISSING))))
        assertEquals("s${R.string.voice_token_missing}", fixable.status)
        assertTrue(fixable.showSettings)
    }

    @Test
    fun everyProblemHasItsOwnWords() {
        val words = VoiceProblem.values().map { problemText(it) }
        assertEquals(words.size, words.toSet().size)
    }
}
