package app.msime.android.ime

import android.app.Activity
import android.os.Looper
import android.os.Vibrator
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.FrameLayout
import android.widget.TextView
import app.msime.android.R
import app.msime.android.credentials.CredentialStore
import app.msime.android.credentials.CredentialVault
import app.msime.android.credentials.SecretCipher
import app.msime.android.input.InputFeedbacks
import app.msime.android.keyboard.KeyAction
import app.msime.android.keyboard.KeyPopup
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.keyboard.KeyboardLayouts
import app.msime.android.keyboard.KeyboardView
import app.msime.android.net.NetFeature
import app.msime.android.net.save
import app.msime.android.panels.PopupLayer
import app.msime.android.panels.ToolStates
import app.msime.android.panels.ToolbarView
import app.msime.android.services.NetworkNotices
import app.msime.android.services.voice.CaptureEnd
import app.msime.android.services.voice.FakeRecorder
import app.msime.android.services.voice.FakeScheduler
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SecretKeys
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import java.io.File
import java.lang.reflect.Proxy
import java.time.Duration
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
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
    private val scheduler = FakeScheduler()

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
            scheduler = scheduler,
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

    private fun dp(value: Float) = value * application.resources.displayMetrics.density

    private fun View.send(action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        dispatchTouchEvent(event)
        event.recycle()
    }

    private fun recognizing() = "识别中" in visibleText()

    private fun holdTheMicrophone(): View {
        ready()
        val mic = microphone()
        mic.send(MotionEvent.ACTION_DOWN, 500f, 500f)
        scheduler.advance(1_000)
        assertEquals(1, recorder.captures.size)
        return mic
    }

    @Test
    fun releasingTheMicrophoneAfterSlidingUpCancels() {
        val mic = holdTheMicrophone()
        mic.send(MotionEvent.ACTION_MOVE, 500f, 500f - dp(50f))
        mic.send(MotionEvent.ACTION_UP, 500f, 500f - dp(50f))
        assertTrue(recorder.last.stopped)
        assertFalse(recognizing())
    }

    @Test
    fun slidingBackDownOnTheMicrophoneFinishesAsUsual() {
        val mic = holdTheMicrophone()
        mic.send(MotionEvent.ACTION_MOVE, 500f, 500f - dp(50f))
        mic.send(MotionEvent.ACTION_MOVE, 500f, 500f)
        assertFalse(recorder.last.stopped)
        mic.send(MotionEvent.ACTION_UP, 500f, 500f)
        assertTrue(visibleText().toString(), recognizing())
    }

    @Test
    fun driftingLeftOnTheMicrophoneStillFinishesAsUsual() {
        val mic = holdTheMicrophone()
        mic.send(MotionEvent.ACTION_MOVE, 500f - dp(60f), 500f)
        mic.send(MotionEvent.ACTION_UP, 500f - dp(60f), 500f)
        assertTrue(visibleText().toString(), recognizing())
    }

    @Test
    fun comingBackDownToTheLeftOfTheWindowStillFinishesAsUsual() {
        val mic = holdTheMicrophone()
        mic.send(MotionEvent.ACTION_MOVE, 500f, 500f - dp(50f))
        mic.send(MotionEvent.ACTION_MOVE, 500f - dp(60f), 500f - dp(20f))
        mic.send(MotionEvent.ACTION_UP, 500f - dp(60f), 500f - dp(20f))
        assertTrue(visibleText().toString(), recognizing())
    }

    private fun theRecordingStopsByItself() {
        recorder.speak(1.0)
        recorder.end(CaptureEnd.STOPPED)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(visibleText().toString(), recognizing())
    }

    @Test
    fun aSelectedWindowStillCancelsAfterTheRecordingStoppedByItself() {
        val mic = holdTheMicrophone()
        mic.send(MotionEvent.ACTION_MOVE, 500f, 500f - dp(50f))
        theRecordingStopsByItself()
        mic.send(MotionEvent.ACTION_UP, 500f, 500f - dp(50f))
        assertFalse(recognizing())
    }

    @Test
    fun aSelectedWindowOnSpaceStillCancelsAfterTheRecordingStoppedByItself() {
        val (keyboard, at) = holdTheSpaceBar()
        keyboard.send(MotionEvent.ACTION_MOVE, at.first, at.second - dp(50f))
        theRecordingStopsByItself()
        keyboard.send(MotionEvent.ACTION_UP, at.first, at.second - dp(50f))
        assertFalse(recognizing())
        assertEquals(0, spaceTyped)
    }

    @Test
    fun theWindowForTheMicrophoneStandsBesideTheFingerNotUnderItOrAcrossTheKeyboard() {
        ready()
        val bar = root.findViewById<ToolbarView>(R.id.toolbar)
        bar.show(emptyList(), 0, ToolStates())
        bar.visibility = View.VISIBLE
        host.toolbarBuilt(bar)
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(root)
        shadowOf(Looper.getMainLooper()).idle()
        val mic = descendants(bar).single { it.contentDescription == "语音输入" }
        val at = IntArray(2).also { mic.getLocationOnScreen(it) }
        val pressed = at[0] + mic.width - dp(20f)
        val middle = at[1] + mic.height / 2f
        assertTrue("$pressed ${root.width}", pressed > root.width / 2)

        mic.send(MotionEvent.ACTION_DOWN, pressed, middle)
        scheduler.advance(1_000)
        mic.send(MotionEvent.ACTION_MOVE, pressed, middle - dp(50f))

        val window = root.findViewById<PopupLayer>(R.id.popup_overlay).let { layer ->
            descendants(layer).filterIsInstance<TextView>().single { it.visibility == View.VISIBLE }
        }.layoutParams as FrameLayout.LayoutParams
        val right = window.leftMargin + window.width
        assertTrue("$right $pressed", right <= pressed - dp(20f))
        assertTrue("$right $pressed", right >= pressed - dp(40f))
    }

    private var spaceTyped = 0

    private fun holdTheSpaceBar(): Pair<KeyboardView, Pair<Float, Float>> {
        ready()
        val keyboard = root.findViewById<KeyboardView>(R.id.keyboard_view)
        keyboard.setKeyPopup(KeyPopup(root.findViewById<PopupLayer>(R.id.popup_overlay)))
        keyboard.setListener(object : KeyboardView.Listener {
            override fun onKey(key: KeyboardLayouts.Key, action: Int) {
                if (action == KeyboardLayouts.ACTION_LONG_PRESS) host.holdSpace() else spaceTyped++
            }

            override fun onHoldReleased(key: KeyboardLayouts.Key, cancelled: Boolean) = host.releaseSpace(cancelled)

            override fun canCancelHold() = host.hearingSpace

            override fun onHeightChanged() = Unit
        })
        keyboard.setLayout(KeyboardLayout.QWERTY)
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val at = spaceCentre(keyboard)
        keyboard.send(MotionEvent.ACTION_DOWN, at.first, at.second)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertTrue(host.hearingSpace)
        return keyboard to at
    }

    private fun spaceCentre(keyboard: KeyboardView): Pair<Float, Float> {
        fun field(name: String): Any? = KeyboardView::class.java.getDeclaredField(name)
            .also { it.isAccessible = true }
            .get(keyboard)
        val rows = field("rows") as List<*>
        val rects = field("keyRects") as List<*>
        rows.forEachIndexed { r, row ->
            (row as List<*>).forEachIndexed { c, key ->
                if ((key as KeyboardLayouts.Key).action == KeyAction.Space) {
                    val rect = (rects[r] as List<*>)[c] as android.graphics.RectF
                    return rect.centerX() to rect.centerY()
                }
            }
        }
        error("no space")
    }

    @Test
    fun releasingSpaceAfterSlidingUpCancelsAndTypesNoSpace() {
        val (keyboard, at) = holdTheSpaceBar()
        keyboard.send(MotionEvent.ACTION_MOVE, at.first, at.second - dp(50f))
        keyboard.send(MotionEvent.ACTION_UP, at.first, at.second - dp(50f))
        assertTrue(recorder.last.stopped)
        assertFalse(recognizing())
        assertEquals(0, spaceTyped)
    }

    @Test
    fun slidingBackDownOnSpaceFinishesAsUsual() {
        val (keyboard, at) = holdTheSpaceBar()
        keyboard.send(MotionEvent.ACTION_MOVE, at.first, at.second - dp(50f))
        keyboard.send(MotionEvent.ACTION_MOVE, at.first, at.second - dp(10f))
        keyboard.send(MotionEvent.ACTION_UP, at.first, at.second - dp(10f))
        assertTrue(visibleText().toString(), recognizing())
        assertEquals(0, spaceTyped)
    }

    private fun snapshot(name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        val bitmap = android.graphics.Bitmap.createBitmap(
            root.width,
            root.height,
            android.graphics.Bitmap.Config.ARGB_8888
        )
        root.draw(android.graphics.Canvas(bitmap))
        File("build/v272").mkdirs()
        File("build/v272/$name.png").outputStream().use {
            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-xhdpi")
    fun shotOfSpace() {
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(root)
        shadowOf(Looper.getMainLooper()).idle()
        val (keyboard, at) = holdTheSpaceBar()
        keyboard.send(MotionEvent.ACTION_MOVE, at.first, at.second - dp(50f))
        snapshot("space-selected")
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-xhdpi")
    fun shotOfMicrophone() {
        ready()
        val bar = root.findViewById<ToolbarView>(R.id.toolbar)
        bar.show(emptyList(), android.graphics.Color.BLACK, ToolStates())
        bar.visibility = View.VISIBLE
        host.toolbarBuilt(bar)
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(root)
        shadowOf(Looper.getMainLooper()).idle()
        val mic = descendants(bar).single { it.contentDescription == "语音输入" }
        val at = IntArray(2).also { mic.getLocationOnScreen(it) }
        val pressed = at[0] + mic.width - dp(20f)
        val middle = at[1] + mic.height / 2f
        mic.send(MotionEvent.ACTION_DOWN, pressed, middle)
        scheduler.advance(1_000)
        mic.send(MotionEvent.ACTION_MOVE, pressed, middle - dp(50f))
        snapshot("microphone-selected")
    }

    private companion object {
        const val KEYBOARD = 7
    }
}
