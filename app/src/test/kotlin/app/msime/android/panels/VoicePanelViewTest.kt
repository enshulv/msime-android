package app.msime.android.panels

import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN")
class VoicePanelViewTest {
    private val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)
    private val events = mutableListOf<String>()

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun shown(view: View): List<String> = descendants(view)
        .filterIsInstance<TextView>()
        .filter { child -> generateSequence<View>(child) { it.parent as? View }.all { it.visibility == View.VISIBLE } }
        .map { it.text.toString() }
        .filter { it.isNotEmpty() }
        .toList()

    private fun tap(view: View, label: String) {
        descendants(view).filterIsInstance<TextView>().first { it.text.toString() == label }.performClick()
    }

    private val panel = VoicePanelView(context).apply {
        listener = object : VoicePanelView.Listener {
            override fun onCancel() {
                events.add("cancel")
            }

            override fun onDone() {
                events.add("done")
            }

            override fun onOpenSettings() {
                events.add("settings")
            }
        }
    }

    @Test
    fun showsStatusTextAndTheButtonsThatApply() {
        panel.render(VoicePanelModel(status = "正在听", text = "今天", showCancel = true, showDone = true))
        assertEquals(listOf("正在听", "今天", "取消", "完成"), shown(panel))
        panel.render(VoicePanelModel(status = "识别中", showCancel = true))
        assertEquals(listOf("识别中", "取消"), shown(panel))
        panel.render(VoicePanelModel(status = "请填写密钥", showSettings = true))
        assertEquals(listOf("请填写密钥", "去设置"), shown(panel))
    }

    @Test
    fun theLockShowsOnceTheRecordingIsLocked() {
        panel.render(VoicePanelModel(status = "正在听", locked = true))
        assertEquals(listOf("正在听", "已锁定"), shown(panel))
    }

    @Test
    fun theButtonsAreLeftOutWhileAFingerIsHoldingTheRecording() {
        panel.render(VoicePanelModel(status = "正在听", holding = true, showCancel = true, showDone = true))
        assertEquals(listOf("正在听"), shown(panel))
    }

    private fun wave(model: VoicePanelModel): View {
        panel.render(model)
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(411, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(236, View.MeasureSpec.EXACTLY)
        )
        panel.layout(0, 0, panel.measuredWidth, panel.measuredHeight)
        return descendants(panel).first { it is VoiceWaveView }
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun theWaveSitsInTheMiddleOfTheRoomAboveTheThumb() {
        val held = wave(VoicePanelModel(status = "松手结束，上滑取消", holding = true, showDone = true))
        assertEquals(80, held.height)
        val middle = (held.parent as View).top + held.top + held.height / 2f
        assertTrue("$middle", middle in 0.4f * panel.height..0.5f * panel.height)
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun theWaveMakesRoomForTheWordsAndComesBack() {
        val said = VoicePanelModel(status = "正在听", text = "今天天气很好", holding = true, showDone = true)
        assertEquals(40, wave(said).height)
        assertEquals(80, wave(said.copy(text = "")).height)
    }

    @Test
    fun ordinarySpeechSwingsWideAndSilenceStaysFlat() {
        assertEquals(0f, waveSwing(0f), 0f)
        assertEquals(0f, waveSwing(0.004f), 0.01f)
        assertTrue(waveSwing(0.03f) in 0.35f..0.5f)
        assertTrue(waveSwing(0.1f) in 0.8f..0.9f)
        assertEquals(1f, waveSwing(0.2f), 0.01f)
    }

    @Test
    fun theButtonsSendTheirActions() {
        panel.render(VoicePanelModel(status = "x", showCancel = true, showDone = true, showSettings = true))
        tap(panel, "取消")
        tap(panel, "完成")
        tap(panel, "去设置")
        assertEquals(listOf("cancel", "done", "settings"), events)
    }

    @Test
    fun theResultCardOffersCopyAndClose() {
        val card = VoiceCardView(context)
        card.onCopy = { events.add("copy $it") }
        card.onClose = { events.add("close") }
        card.render("会议改到三点")
        assertEquals(View.VISIBLE, card.visibility)
        tap(card, "复制")
        tap(card, "关闭")
        assertEquals(listOf("copy 会议改到三点", "close"), events)
        card.render(null)
        assertEquals(View.GONE, card.visibility)
    }
}
