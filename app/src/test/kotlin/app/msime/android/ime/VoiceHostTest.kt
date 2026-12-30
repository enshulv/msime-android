package app.msime.android.ime

import android.os.Vibrator
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.TextView
import app.msime.android.R
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.CredentialVault
import app.msime.android.credentials.SecretCipher
import app.msime.android.input.InputFeedbacks
import app.msime.android.net.NetFeature
import app.msime.android.net.save
import app.msime.android.panels.ToolbarView
import app.msime.android.services.NetworkNotices
import app.msime.android.services.voice.FakeRecorder
import app.msime.android.services.voice.FakeScheduler
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class VoiceHostTest {
    private val application = RuntimeEnvironment.getApplication()
    private val context = ContextThemeWrapper(application, R.style.Theme_Msime)
    private val settings = SettingsStore(application)
    private val recorder = FakeRecorder()
    private val info = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
    private var closed = 0
    private var composing = false

    private val connection = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)
    ) { _, method, _ -> method.returnType == Boolean::class.javaPrimitiveType } as InputConnection

    private val plain = object : SecretCipher {
        override fun seal(plain: ByteArray, context: ByteArray) = plain.copyOf()

        override fun open(sealed: ByteArray, context: ByteArray) = sealed.copyOf()
    }
    private val credentials = CredentialStore(File(application.filesDir, "test-credentials"), plain)

    private val host by lazy {
        VoiceHost(
            context = application,
            editor = EditorGateway({ connection }, { info }),
            info = { info },
            composing = { composing },
            closePanels = { closed++ },
            recorder = recorder,
            scheduler = FakeScheduler(),
            background = Executor { },
            credentials = credentials,
            vault = CredentialVault(credentials)
        )
    }

    private val toolbar = ToolbarView(context)

    private val root by lazy {
        LayoutInflater.from(context).inflate(R.layout.ime_input, null).also { host.attached(it) }
    }

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun visibleText(): List<String> = descendants(root)
        .filterIsInstance<TextView>()
        .filter { child -> generateSequence<View>(child) { it.parent as? View }.all { it.visibility == View.VISIBLE } }
        .map { it.text.toString() }
        .toList()

    private fun microphones(): List<View> = descendants(toolbar).filter { it.contentDescription == "语音输入" }.toList()

    private fun microphone(): View = microphones().single()

    private fun switchOn() {
        switchOnWithoutARecord()
        NetworkNotices(application).accept(NetworkNotices(application).offer(NetFeature.VOICE))
    }

    private fun switchOnWithoutARecord() {
        settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, true)
        VoiceSettings(settings).setAsrProvider(AsrProvider.OPENAI)
        credentials.save(SecretKeys.VoiceInputAsrTokenOpenai.KEY, "k", AsrProvider.OPENAI.endpoint)
    }

    private fun allowMicrophone() = shadowOf(application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    private fun startTyping() {
        host.toolbarBuilt(toolbar)
        root
        host.inputStarted(info, false)
    }

    private fun key(code: Int) = host.key(KeyEvent(KeyEvent.ACTION_DOWN, code))

    @Test
    fun holdingSpaceRecordsOnlyOnceVoiceIsSetUpAndReleasingEndsIt() {
        startTyping()
        allowMicrophone()
        host.holdSpace()
        assertFalse(host.hearingSpace)

        switchOn()
        host.holdSpace()
        assertTrue(host.hearingSpace)

        assertTrue(host.releaseSpace(cancelled = false))
        assertFalse(host.hearingSpace)
    }

    @Test
    fun holdingSpaceWithTheMicrophoneTakenElsewhereSaysSoAndStillTypesTheSpace() {
        switchOn()
        allowMicrophone()
        recorder.broken = true
        startTyping()

        host.holdSpace()

        assertFalse(host.hearingSpace)
        assertTrue(visibleText().toString(), application.getString(R.string.voice_capture_failed) in visibleText())
        assertFalse(host.releaseSpace(cancelled = false))
    }

    @Test
    fun aKeyDuringARecordingFromSpaceLeavesTheRecordingAlone() {
        switchOn()
        allowMicrophone()
        startTyping()
        host.holdSpace()

        host.softKey()

        assertTrue(host.hearingSpace)
        assertTrue(host.releaseSpace(cancelled = false))
    }

    @Test
    fun holdingSpaceWithoutTheMicrophonePermissionAsksForNothing() {
        switchOn()
        startTyping()
        host.holdSpace()
        assertFalse(host.hearingSpace)
        assertNull(shadowOf(application).nextStartedActivity)
    }

    @Test
    fun theToolbarButtonShowsOnlyWhileVoiceIsOn() {
        settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, false)
        startTyping()
        assertEquals(0, microphones().size)
        switchOn()
        host.viewUpdated()
        assertEquals(1, microphones().size)
    }

    @Test
    fun aPasswordFieldHasNoMicrophone() {
        switchOn()
        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        startTyping()
        assertEquals(0, microphones().size)
    }

    @Test
    fun recordingCoversTheKeysWithThePanelAndHidingTheKeyboardStopsIt() {
        switchOn()
        allowMicrophone()
        startTyping()
        assertFalse("正在听" in visibleText())
        microphone().performClick()
        assertTrue("正在听" in visibleText())
        assertEquals(1, closed)
        host.inputViewFinished()
        assertFalse("正在听" in visibleText())
        assertTrue(recorder.last.stopped)
    }

    @Test
    fun withoutThePermissionTheSystemIsAsked() {
        switchOn()
        startTyping()
        assertNull(shadowOf(application).peekNextStartedActivity())
        microphone().performClick()
        descendants(root).filterIsInstance<TextView>().first { it.text.toString() == "允许录音" }.performClick()
        assertEquals(
            "app.msime.android.home.MicPermissionActivity",
            shadowOf(application).nextStartedActivity.component?.className
        )
        assertTrue(recorder.captures.isEmpty())
    }

    @Test
    fun theBackKeyCancelsARecordingAndIsOtherwiseLeftAlone() {
        switchOn()
        allowMicrophone()
        startTyping()
        assertFalse(key(KeyEvent.KEYCODE_BACK))
        microphone().performClick()
        assertFalse(key(KeyEvent.KEYCODE_A))
        assertTrue(key(KeyEvent.KEYCODE_BACK))
        assertTrue(recorder.last.stopped)
    }

    @Test
    fun withoutARecordThePanelSaysSoAndItsButtonOpensTheSettings() {
        switchOnWithoutARecord()
        allowMicrophone()
        startTyping()
        microphone().performClick()
        assertTrue(visibleText().toString(), "需要确认后才会联网" in visibleText())
        assertTrue(recorder.captures.isEmpty())
        descendants(root).filterIsInstance<TextView>().first { it.text.toString() == "去设置" }.performClick()
        assertEquals(
            "app.msime.android.settings.SettingsActivity",
            shadowOf(application).nextStartedActivity.component?.className
        )
    }

    private fun press(code: Int, repeat: Int = 0, device: Int = KEYBOARD) =
        host.key(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, code, repeat, 0, device, 0))

    private fun lift(code: Int) = host.keyUp(KeyEvent(KeyEvent.ACTION_UP, code))

    private fun ready() {
        switchOn()
        allowMicrophone()
        startTyping()
    }

    @Test
    fun holdingRightAltRecordsAndReleasingItStops() {
        ready()
        assertTrue(press(KeyEvent.KEYCODE_ALT_RIGHT))
        assertTrue(press(KeyEvent.KEYCODE_ALT_RIGHT, repeat = 1))
        assertEquals(1, recorder.captures.size)
        assertFalse(recorder.last.stopped)
        assertTrue(lift(KeyEvent.KEYCODE_ALT_RIGHT))
        assertTrue(recorder.last.stopped)
    }

    @Test
    fun aSpaceWhileHoldingLocksTheRecordingPastTheRelease() {
        ready()
        press(KeyEvent.KEYCODE_ALT_RIGHT)
        assertTrue(press(KeyEvent.KEYCODE_SPACE))
        lift(KeyEvent.KEYCODE_SPACE)
        lift(KeyEvent.KEYCODE_ALT_RIGHT)
        assertFalse(recorder.last.stopped)
        assertTrue(press(KeyEvent.KEYCODE_ESCAPE))
        assertTrue(recorder.last.stopped)
    }

    @Test
    fun theShortcutsAreLeftAloneWhileVoiceIsOffOrTheFieldIsAPassword() {
        allowMicrophone()
        startTyping()
        assertFalse(press(KeyEvent.KEYCODE_ALT_RIGHT))
        switchOn()
        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        host.inputStarted(info, false)
        assertFalse(press(KeyEvent.KEYCODE_ALT_RIGHT))
        assertTrue(recorder.captures.isEmpty())
    }

    @Test
    fun aShortcutDuringACompositionRecordsNothing() {
        ready()
        composing = true
        assertTrue(press(KeyEvent.KEYCODE_ALT_RIGHT))
        assertTrue(recorder.captures.isEmpty())
    }

    @Test
    fun holdingWithoutThePermissionAsksAndTheNextHoldRecords() {
        switchOn()
        startTyping()
        assertTrue(press(KeyEvent.KEYCODE_ALT_RIGHT))
        assertEquals(
            "app.msime.android.home.MicPermissionActivity",
            shadowOf(application).nextStartedActivity.component?.className
        )
        assertTrue(recorder.captures.isEmpty())
        allowMicrophone()
        press(KeyEvent.KEYCODE_ALT_RIGHT)
        assertEquals(1, recorder.captures.size)
    }

    @Test
    fun switchingApplicationsWhileHoldingCancelsAndForgetsTheHeldKeys() {
        ready()
        press(KeyEvent.KEYCODE_ALT_RIGHT)
        host.inputViewFinished()
        assertTrue(recorder.last.stopped)
        host.inputStarted(info, false)
        press(KeyEvent.KEYCODE_ALT_RIGHT)
        assertEquals(2, recorder.captures.size)
    }

    @Test
    fun aNewFieldWhileHoldingCancelsTheRecording() {
        ready()
        press(KeyEvent.KEYCODE_ALT_RIGHT)
        host.inputStarted(info, false)
        assertTrue(recorder.last.stopped)
        assertFalse(lift(KeyEvent.KEYCODE_ALT_RIGHT))
    }

    @Test
    fun removingTheKeyboardThatIsHoldingEndsTheRecording() {
        ready()
        press(KeyEvent.KEYCODE_ALT_RIGHT)
        host.deviceRemoved(KEYBOARD + 1)
        assertFalse(recorder.last.stopped)
        host.deviceRemoved(KEYBOARD)
        assertTrue(recorder.last.stopped)
    }

    private fun vibratedFor() = shadowOf(application.getSystemService(Vibrator::class.java)).milliseconds

    private fun keyboardVibration(mode: Int) {
        settings.setInt(SettingKeys.AndroidHapticMode.STORAGE, mode)
        InputFeedbacks.init(application)
    }

    @Test
    fun aRecordingStartedByTheMicrophoneVibratesEvenWithKeyVibrationOff() {
        keyboardVibration(SettingsStore.FEEDBACK_DISABLED)
        ready()
        microphone().performClick()
        assertEquals(30L, vibratedFor())
    }

    @Test
    fun aRecordingStartedByAShortcutVibrates() {
        keyboardVibration(SettingsStore.FEEDBACK_ENABLED)
        ready()
        press(KeyEvent.KEYCODE_ALT_RIGHT)
        assertEquals(30L, vibratedFor())
    }

    @Test
    fun theStartVibrationCanBeSwitchedOff() {
        settings.setBool(SettingKeys.AndroidVoiceStartVibration.STORAGE, false)
        ready()
        microphone().performClick()
        assertEquals(1, recorder.captures.size)
        assertEquals(0L, vibratedFor())
    }

    @Test
    fun withoutThePermissionNothingVibrates() {
        switchOn()
        startTyping()
        microphone().performClick()
        assertEquals(0L, vibratedFor())
    }

    @Test
    fun holdingSpaceVibratesForItselfAndTakesTheKeysPlace() {
        keyboardVibration(SettingsStore.FEEDBACK_ENABLED)
        ready()
        host.holdSpace()
        assertEquals(30L, vibratedFor())
        assertTrue(host.spaceHoldFelt)
    }

    @Test
    fun holdingSpaceWithTheStartVibrationOffLeavesTheKeyToAnswer() {
        settings.setBool(SettingKeys.AndroidVoiceStartVibration.STORAGE, false)
        ready()
        host.holdSpace()
        assertTrue(host.hearingSpace)
        assertFalse(host.spaceHoldFelt)
    }

    @Test
    fun aHoldThatRecordsNothingLeavesTheKeyToAnswer() {
        ready()
        host.holdSpace()
        host.releaseSpace(cancelled = true)
        recorder.broken = true
        host.holdSpace()
        assertFalse(host.spaceHoldFelt)
    }

    private companion object {
        const val KEYBOARD = 7
    }
}
