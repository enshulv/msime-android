package app.msime.android.ime

import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.SecretCipher
import app.msime.android.net.Harness
import app.msime.android.services.voice.FakeRecorder
import app.msime.android.services.voice.FakeScheduler
import app.msime.android.services.voice.FakeTarget
import app.msime.android.services.voice.VoicePhase
import app.msime.android.services.voice.VoiceProblem
import app.msime.android.services.voice.VoiceServices
import app.msime.android.services.voice.VoiceSession
import app.msime.android.services.voice.VoiceStatus
import app.msime.android.services.voice.local.FakeInstalled
import app.msime.android.services.voice.local.FakeRuntime
import app.msime.android.services.voice.local.FakeStreamingModel
import app.msime.android.services.voice.local.LocalAsrModel
import app.msime.android.services.voice.local.LocalVoice
import app.msime.android.services.voice.local.QueuedExecutor
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.VoiceSettings
import java.io.File
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LocalVoiceWiringTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val net = Harness()
    private val settings = VoiceSettings(net.settings)
    private val recorder = FakeRecorder()
    private val target = FakeTarget()
    private val runtime = FakeRuntime()
    private val installed = FakeInstalled(LocalAsrModel.STREAMING.id)
    private val work = QueuedExecutor()
    private val local = LocalVoice(runtime, installed, 8, work, FakeScheduler())
    private val plain = object : SecretCipher {
        override fun seal(plain: ByteArray, context: ByteArray) = plain.copyOf()

        override fun open(sealed: ByteArray, context: ByteArray) = sealed.copyOf()
    }
    private val services by lazy {
        val credentials = CredentialStore(File(folder.root, "c"), plain)
        VoiceServices(settings, credentials, net.client, Executor { }, FakeScheduler(), local)
    }
    private val session = VoiceSession(recorder, target, Executor { it.run() }, FakeScheduler(), { it }, {}, {}, {})
    private var facts = EditorFacts(password = false, noLearning = false, composing = false)
    private val voice by lazy { VoiceInput(settings, services, session, { facts }, { true }, {}, {}, { true }) }

    private fun switchOn() {
        net.settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, true)
    }

    @Test
    fun anInstalledModelRecordsAndCommitsWithoutAnyKey() {
        switchOn()
        voice.micTapped()
        work.run()
        val decoder = (runtime.models.single() as FakeStreamingModel).last
        decoder.now = "今天 天气"
        recorder.speak(1.0)
        work.run()
        assertEquals("今天天气", target.composing)

        session.finish()
        recorder.end()
        work.run()

        assertEquals(listOf("今天天气"), target.committed)
        assertEquals(VoicePhase.IDLE, session.state.phase)
    }

    @Test
    fun aMissingModelRefusesAndPointsAtSettings() {
        switchOn()
        installed.present.clear()

        voice.micTapped()

        assertTrue(recorder.captures.isEmpty())
        assertEquals(VoiceStatus.Problem(VoiceProblem.LOCAL_UNAVAILABLE), session.state.status)
    }

    @Test
    fun theChosenModelIsTheOneThatMustBeInstalled() {
        switchOn()
        net.settings.setString(SettingKeys.VoiceInputLocalAsrModel.STORAGE, LocalAsrModel.SENSE_VOICE.id)

        voice.micTapped()

        assertEquals(VoiceStatus.Problem(VoiceProblem.LOCAL_UNAVAILABLE), session.state.status)
    }

    @Test
    fun anEditorThatForbidsLearningStillRecordsLocally() {
        switchOn()
        facts = EditorFacts(password = false, noLearning = true, composing = false)

        voice.micTapped()

        assertEquals(VoicePhase.RECORDING, session.state.phase)
    }

    @Test
    fun aLocalRecordingStreamsAndHasNoUploadLimit() {
        switchOn()

        val plan = services.plan(allowPolish = true)

        assertTrue(plan.streaming)
        assertNull(plan.maxBytes)
    }
}
