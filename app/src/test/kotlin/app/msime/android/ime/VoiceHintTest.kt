package app.msime.android.ime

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
import app.msime.android.panels.ToolbarView
import app.msime.android.panels.VoicePanelView
import app.msime.android.services.voice.FakeRecorder
import app.msime.android.services.voice.FakeScheduler
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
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
class VoiceHintTest {
    private val application = RuntimeEnvironment.getApplication()
    private val context = ContextThemeWrapper(application, R.style.Theme_Msime)
    private val settings = SettingsStore(application)
    private val recorder = FakeRecorder()
    private val scheduler = FakeScheduler()
    private val info = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT }
    private var composing = false

    private val connection = Proxy.newProxyInstance(
        InputConnection::class.java.classLoader,
        arrayOf(InputConnection::class.java)
    ) { _, method, _ -> method.returnType == Boolean::class.javaPrimitiveType } as InputConnection

    private val plain = object : SecretCipher {
        override fun seal(plain: ByteArray, context: ByteArray) = plain.copyOf()

        override fun open(sealed: ByteArray, context: ByteArray) = sealed.copyOf()
    }
    private val credentials = CredentialStore(File(application.filesDir, "hint-credentials"), plain)

    private val host by lazy {
        VoiceHost(
            context = application,
            editor = EditorGateway({ connection }, { info }),
            info = { info },
            composing = { composing },
            closePanels = {},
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

    private fun visible(): List<TextView> = descendants(root)
        .filterIsInstance<TextView>()
        .filter { child -> generateSequence<View>(child) { it.parent as? View }.all { it.visibility == View.VISIBLE } }
        .toList()

    private fun said() = visible().map { it.text.toString() }

    private fun tap(label: String) = visible().first { it.text.toString() == label }.performClick()

    private fun started() = shadowOf(application).nextStartedActivity

    private fun startTyping() {
        host.toolbarBuilt(toolbar)
        root
        host.inputStarted(info, false)
    }

    private fun voiceOn(value: Boolean = true) = settings.setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, value)

    private fun allowMicrophone() = shadowOf(application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    private fun holdAndRelease(): Boolean {
        host.holdSpace()
        return host.releaseSpace(cancelled = false)
    }

    @Test
    fun holdingSpaceBeforeAnyChoiceSaysVoiceIsOffAndOffersToTurnItOn() {
        startTyping()

        host.holdSpace()

        assertTrue(said().toString(), "语音输入还没开启" in said())
        assertFalse(host.hearingSpace)
        assertFalse(host.releaseSpace(cancelled = false))
        assertTrue("语音输入还没开启" in said())
        tap("去开启")
        val opened = started()
        assertEquals(SettingsActivity::class.java.name, opened.component?.className)
        assertEquals(SettingPage.VOICE.name, opened.getStringExtra(SettingsActivity.EXTRA_PAGE))
        assertFalse("语音输入还没开启" in said())
    }

    @Test
    fun theHintSurvivesARedrawAndCanBeClosed() {
        startTyping()
        holdAndRelease()

        host.viewUpdated()
        assertTrue("语音输入还没开启" in said())

        tap("关闭")
        assertFalse("语音输入还没开启" in said())
        assertNull(started())
    }

    @Test
    fun theBackKeyClosesAHint() {
        startTyping()
        holdAndRelease()

        assertTrue(host.key(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertFalse("语音输入还没开启" in said())
    }

    @Test
    fun voiceSwitchedOffLeavesTheSpaceBarAlone() {
        voiceOn(false)
        startTyping()

        assertFalse(holdAndRelease())

        assertFalse("语音输入还没开启" in said())
        assertNull(started())
    }

    @Test
    fun aPasswordFieldAndACompositionShowNoVoiceHint() {
        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        startTyping()
        assertFalse(holdAndRelease())
        assertFalse("语音输入还没开启" in said())

        info.inputType = InputType.TYPE_CLASS_TEXT
        composing = true
        host.inputStarted(info, false)
        assertFalse(holdAndRelease())
        assertFalse("语音输入还没开启" in said())
    }

    @Test
    fun aHintDoesNotFollowIntoThenNextField() {
        startTyping()
        holdAndRelease()

        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        host.inputStarted(info, false)

        assertFalse("语音输入还没开启" in said())
    }

    @Test
    fun withoutThePermissionTheHintOffersToAskForIt() {
        voiceOn()
        startTyping()

        assertFalse(holdAndRelease())

        assertTrue(said().toString(), "还没有录音权限" in said())
        assertNull(started())
        tap("允许录音")
        assertEquals("app.msime.android.home.MicPermissionActivity", started().component?.className)
    }

    @Test
    fun withoutTheModelTheHintLeadsToTheDownload() {
        voiceOn()
        allowMicrophone()
        startTyping()

        assertFalse(holdAndRelease())

        assertTrue(said().toString(), "语音识别模型还没下载" in said())
        assertTrue(recorder.captures.isEmpty())
        tap("下载模型")
        val opened = started()
        assertEquals(SettingPage.VOICE.name, opened.getStringExtra(SettingsActivity.EXTRA_PAGE))
        assertTrue(opened.getBooleanExtra(SettingsActivity.EXTRA_VOICE_DOWNLOAD, false))
    }

    @Test
    fun aMissingKeyHintLeadsToThatKey() {
        voiceOn()
        allowMicrophone()
        VoiceSettings(settings).setAsrProvider(AsrProvider.GROQ)
        startTyping()

        holdAndRelease()

        assertTrue(said().toString(), "请填写语音服务的密钥" in said())
        tap("去设置")
        assertEquals("voice_input.asr_token_groq", started().getStringExtra(SettingsActivity.EXTRA_ANCHOR))
    }

    @Test
    fun tappingTheMicrophoneSaysTheSameThings() {
        startTyping()
        descendants(toolbar).single { it.contentDescription == "语音输入" }.performClick()

        assertTrue(said().toString(), "语音输入还没开启" in said())
        assertNull(started())
    }

    private fun panelCoversTheKeys() = descendants(root)
        .filterIsInstance<VoicePanelView>()
        .single()
        .visibility == View.VISIBLE

    private fun tapMicrophone() = descendants(toolbar).single { it.contentDescription == "语音输入" }.performClick()

    @Test
    fun theSpaceHintLeavesTheKeysUncovered() {
        startTyping()

        holdAndRelease()

        assertTrue("语音输入还没开启" in said())
        assertFalse(panelCoversTheKeys())
    }

    @Test
    fun theHeldSpacesOwnTapKeepsTheHintAndTheNextKeyClosesIt() {
        startTyping()
        holdAndRelease()

        host.softKey()
        assertTrue("语音输入还没开启" in said())

        host.softKey()
        assertFalse("语音输入还没开启" in said())
    }

    @Test
    fun afterACancelledHoldTheFirstKeyClosesTheHint() {
        startTyping()
        host.holdSpace()
        host.releaseSpace(cancelled = true)

        host.softKey()

        assertFalse("语音输入还没开启" in said())
    }

    @Test
    fun aHardwareKeyClosesTheSpaceHintAndIsNotSwallowed() {
        for (code in listOf(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ENTER)) {
            startTyping()
            holdAndRelease()

            assertFalse(host.key(KeyEvent(KeyEvent.ACTION_DOWN, code)))

            assertFalse("$code", "语音输入还没开启" in said())
        }
    }

    @Test
    fun theMicrophoneHintStillCoversTheKeysAndStaysThroughAKey() {
        startTyping()
        tapMicrophone()

        host.softKey()

        assertTrue("语音输入还没开启" in said())
        assertTrue(panelCoversTheKeys())
    }

    @Test
    fun theMicrophoneAfterAClosedSpaceHintUsesThePanelAgain() {
        startTyping()
        holdAndRelease()
        tap("关闭")

        tapMicrophone()

        assertTrue(panelCoversTheKeys())
    }

    @Test
    fun theMicrophoneOverASpaceHintUsesThePanel() {
        startTyping()
        holdAndRelease()

        tapMicrophone()

        assertTrue(panelCoversTheKeys())
        assertEquals(1, said().count { it == "语音输入还没开启" })
    }

    @Test
    fun aHintThatTimedOutDuringTheHoldDoesNotMoveTheNextOne() {
        startTyping()
        host.holdSpace()
        scheduler.advance(7_000)
        host.releaseSpace(cancelled = false)

        tapMicrophone()

        assertTrue(panelCoversTheKeys())
    }
}
