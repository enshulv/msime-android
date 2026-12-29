package app.msime.android.settings.ui

import android.content.DialogInterface
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import app.msime.android.R
import app.msime.android.home.MicPermissionActivity
import app.msime.android.resources.FetchResult
import app.msime.android.resources.OptionalResources
import app.msime.android.resources.ResourceFetcher
import app.msime.android.resources.SPEECH_DETECTOR
import app.msime.android.services.voice.local.FakeSpeechCatalog
import app.msime.android.services.voice.local.LocalAsrModel
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsActivity
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class VoiceEntryPageTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val app get() = RuntimeEnvironment.getApplication()
    private val shared = Class.forName("app.msime.android.resources.AppResourcesKt")
        .getDeclaredField("shared")
        .also { it.isAccessible = true }
    private var network = FetchResult.DONE
    private val pending = ArrayDeque<Runnable>()
    private var held = false
    private lateinit var resources: OptionalResources

    @Before
    fun fresh() {
        SettingsStore(app).raw().edit().clear().commit()
        val fetcher = ResourceFetcher { url, target, _, progress ->
            if (network == FetchResult.DONE) {
                val bytes = FakeSpeechCatalog.content(url)
                target.writeBytes(bytes)
                progress(bytes.size.toLong())
            }
            network
        }
        resources = FakeSpeechCatalog.resources(
            folder.newFolder("r"),
            fetcher,
            worker = { if (held) pending.add(it) else it.run() }
        )
        shared.set(null, resources)
    }

    @After
    fun release() {
        shared.set(null, null)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun open(extra: Boolean = false): SettingsActivity {
        val intent = Intent(app, SettingsActivity::class.java)
            .putExtra(SettingsActivity.EXTRA_PAGE, SettingPage.VOICE.name)
        if (extra) intent.putExtra(SettingsActivity.EXTRA_VOICE_DOWNLOAD, true)
        return Robolectric.buildActivity(SettingsActivity::class.java, intent).setup().get().also { idle() }
    }

    private fun seen(view: View): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(seen(view.getChildAt(i)))
    }

    private fun SettingsActivity.content(): ViewGroup = findViewById(R.id.settings_content)

    private fun SettingsActivity.texts() =
        seen(content()).filterIsInstance<TextView>().map { it.text.toString() }.toList()

    private fun SettingsActivity.says(part: String) = texts().any { part in it }

    private fun SettingsActivity.rows() = seen(content()).mapNotNull { it.tag as? String }.toList()

    private fun SettingsActivity.tap(label: String) {
        seen(content()).filterIsInstance<TextView>().first { it.text.toString() == label }.performClick()
        idle()
    }

    private fun dialog() = ShadowDialog.getLatestDialog() as AlertDialog?

    private fun AlertDialog.message() = findViewById<TextView>(android.R.id.message)!!.text.toString()

    private fun AlertDialog.accept() {
        getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    private fun switchVoice(value: Boolean) =
        SettingsStore(app).setBool(SettingKeys.VoiceInputVoiceInput.STORAGE, value)

    private fun allowMicrophone() = shadowOf(app).grantPermissions(android.Manifest.permission.RECORD_AUDIO)

    private fun installed(id: String) = resources.ready(id) != null

    @Test
    fun aMissingModelIsSaidBesideTheSwitchWithASizeAndADownloadButton() {
        val screen = open()

        assertTrue(screen.texts().toString(), screen.says("识别模型还没下载"))
        assertTrue("下载" in screen.texts())
        assertTrue(screen.says("Apache-2.0"))
    }

    @Test
    fun downloadingFromThePageInstallsBothAndSaysItWorks() {
        switchVoice(true)
        allowMicrophone()
        val screen = open()

        screen.tap("下载")
        dialog()!!.accept()

        assertTrue(installed(LocalAsrModel.STREAMING.id))
        assertTrue(installed(SPEECH_DETECTOR))
        assertTrue(screen.texts().toString(), "可以用了" in screen.texts())
        assertFalse("下载" in screen.texts())
    }

    @Test
    fun aDownloadShowsProgressCanBeCancelledAndAFailureCanBeRetried() {
        switchVoice(true)
        allowMicrophone()
        val screen = open()
        held = true

        screen.tap("下载")
        dialog()!!.accept()

        assertTrue(screen.texts().toString(), screen.says("正在下载"))
        assertTrue("取消" in screen.texts())
        screen.tap("取消")
        held = false
        pending.removeFirst().run()
        screen.onResumeAgain()
        assertTrue(screen.texts().toString(), "下载" in screen.texts())

        network = FetchResult.FAILED
        screen.tap("下载")
        dialog()!!.accept()
        assertTrue(screen.texts().toString(), screen.says("下载失败"))

        network = FetchResult.DONE
        screen.tap("重试")
        assertTrue(screen.texts().toString(), "可以用了" in screen.texts())
    }

    private fun SettingsActivity.onResumeAgain() {
        onWindowFocusChanged(true)
        idle()
    }

    @Test
    fun theStatusFollowsTheChosenModel() {
        switchVoice(true)
        allowMicrophone()
        val screen = open()
        screen.tap("下载")
        dialog()!!.accept()
        resources.delete(SPEECH_DETECTOR)

        SettingsStore(app).setString(SettingKeys.VoiceInputLocalAsrModel.STORAGE, LocalAsrModel.OFFLINE.id)
        screen.onResumeAgain()

        assertTrue(screen.texts().toString(), screen.says("识别模型还没下载"))
    }

    @Test
    fun turningVoiceOnWithoutTheModelOffersTheDownloadAndThenAsksForTheMicrophone() {
        val screen = open()

        seen(screen.content()).filterIsInstance<CompoundButton>()
            .first { it.contentDescription == "语音输入" }.performClick()
        idle()
        val confirm = dialog()!!
        assertTrue(confirm.message(), "录音" in confirm.message())
        confirm.accept()

        assertTrue(installed(LocalAsrModel.STREAMING.id))
        assertEquals(MicPermissionActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
    }

    @Test
    fun aDeclinedDownloadFetchesNothing() {
        allowMicrophone()
        val screen = open()

        screen.tap("下载")
        dialog()!!.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()

        assertFalse(installed(LocalAsrModel.STREAMING.id))
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test
    fun arrivingFromTheKeyboardBringsUpTheDownloadConfirmation() {
        open(extra = true)

        val confirm = dialog()!!
        assertTrue(confirm.isShowing)
        assertFalse(installed(LocalAsrModel.STREAMING.id))
        confirm.accept()
        assertTrue(installed(LocalAsrModel.STREAMING.id))
    }

    @Test
    fun onTheDeviceNoCloudKeyOrConnectionTestIsShown() {
        val screen = open()

        assertEquals(emptyList<String>(), screen.rows().filter { "token" in it || "app_key" in it })
        assertFalse("测试配置与查询模型" in screen.texts())
        assertFalse("服务密钥" in screen.texts())
    }

    @Test
    fun aCloudServiceShowsItsOwnKeyAndTheConnectionTest() {
        VoiceSettings(SettingsStore(app)).setAsrProvider(AsrProvider.GROQ)

        val screen = open()

        assertEquals(listOf("voice_input.asr_token_groq"), screen.rows().filter { "token" in it || "app_key" in it })
        assertTrue("测试配置与查询模型" in screen.texts())
        assertFalse(screen.says("识别模型还没下载"))
        assertTrue(screen.texts().toString(), screen.says("还没填密钥"))
    }

    @Test
    fun searchingFindsVoiceModelAndDownload() {
        shared.set(null, null)
        val home = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        idle()
        val field = home.findViewById<EditText>(R.id.settings_search)
        for (word in listOf("语音", "模型", "下载")) {
            field.setText(word)
            idle()
            assertTrue(word, "本地识别模型" in home.texts())
        }
    }
}
