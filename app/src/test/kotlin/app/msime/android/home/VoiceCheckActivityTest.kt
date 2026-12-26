package app.msime.android.home

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.settings.AsrProvider
import app.msime.android.settings.SettingPage
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.VoiceSettings
import app.msime.android.settings.ui.ExternalEntries
import org.junit.Assert.assertEquals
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
class VoiceCheckActivityTest {
    private val application = RuntimeEnvironment.getApplication()

    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(views(view.getChildAt(i)))
    }

    private fun texts(root: View) = views(root).filterIsInstance<TextView>().map { it.text.toString() }.toList()

    @Test
    fun thePageIsListedOnTheVoiceSettingsPage() {
        val entry = ExternalEntries.load(application)
            .single { it.component.className == VoiceCheckActivity::class.java.name }

        assertEquals(SettingPage.VOICE, entry.item.page)
    }

    @Test
    fun aTestWithoutAKeyShowsWhatIsMissing() {
        VoiceSettings(SettingsStore(application)).setAsrProvider(AsrProvider.OPENAI)
        val activity = Robolectric.buildActivity(VoiceCheckActivity::class.java).setup().get()
        val root: View = activity.findViewById(android.R.id.content)
        val title = views(root).filterIsInstance<TextView>().first { it.text.toString() == "测试配置" }

        generateSequence<View>(title) { it.parent as? View }.first { it.hasOnClickListeners() }.performClick()
        val deadline = System.currentTimeMillis() + 5_000
        while ("请填写语音服务的密钥" !in texts(root) && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(20)
        }

        assertTrue(texts(root).toString(), "请填写语音服务的密钥" in texts(root))
    }
}
