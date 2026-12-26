package app.msime.android.panels

import android.app.Activity
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.msime.android.R
import app.msime.android.handwriting.HandwritingNotice
import app.msime.android.handwriting.HandwritingState
import app.msime.android.handwriting.ModelDownload
import app.msime.android.handwriting.NoticeAction
import app.msime.android.handwriting.Stroke
import java.util.concurrent.TimeUnit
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
class HandwritingPanelTest {
    private val strokes = mutableListOf<Stroke>()
    private val actions = mutableListOf<String>()

    private val recording = object : HandwritingPanel.Listener {
        override fun onCanvasSize(width: Float, height: Float) {
            actions.add("size")
        }

        override fun onStroke(stroke: Stroke) {
            strokes.add(stroke)
        }

        override fun onBackspace() {
            actions.add("backspace")
        }

        override fun onClear() {
            actions.add("clear")
        }

        override fun onSpace() {
            actions.add("space")
        }

        override fun onEnter() {
            actions.add("enter")
        }

        override fun onPunctuation(key: Char) {
            actions.add("punctuation $key")
        }

        override fun onKeyboard() {
            actions.add("keyboard")
        }

        override fun onNoticeAction(action: NoticeAction) {
            actions.add(action.name)
        }
    }

    private val panel = HandwritingPanel(RuntimeEnvironment.getApplication()).also { panel ->
        panel.listener = recording
        panel.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY)
        )
        panel.layout(0, 0, 1000, 700)
    }

    private fun views(view: View): List<View> {
        val group = view as? ViewGroup ?: return listOf(view)
        return listOf(view) + (0 until group.childCount).flatMap { views(group.getChildAt(it)) }
    }

    private fun key(label: String): View =
        views(panel).first { it.contentDescription == label || (it as? TextView)?.text == label }

    private fun visibleText() = views(panel).filterIsInstance<TextView>()
        .filter { view -> generateSequence<View>(view) { it.parent as? View }.all { it.visibility == View.VISIBLE } }
        .map { it.text.toString() }

    private fun touch(view: View, action: Int, x: Float, y: Float) {
        val event = MotionEvent.obtain(0, 0, action, x, y, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }

    @Test
    fun draggingOnTheCanvasDeliversOneStroke() {
        touch(panel.canvas, MotionEvent.ACTION_DOWN, 10f, 10f)
        touch(panel.canvas, MotionEvent.ACTION_MOVE, 60f, 20f)
        touch(panel.canvas, MotionEvent.ACTION_UP, 60f, 20f)
        assertEquals(listOf(10f, 60f), strokes.single().map { it.x })
    }

    @Test
    fun aTouchTheSystemCancelsIsDropped() {
        touch(panel.canvas, MotionEvent.ACTION_DOWN, 10f, 10f)
        touch(panel.canvas, MotionEvent.ACTION_CANCEL, 10f, 10f)
        touch(panel.canvas, MotionEvent.ACTION_UP, 10f, 10f)
        assertTrue(strokes.isEmpty())
    }

    @Test
    fun theCanvasReportsItsSize() {
        assertTrue("size" in actions)
    }

    @Test
    fun theEditingKeysReport() {
        actions.clear()
        for (label in listOf("清空", "空格", "回车", "键盘", "，", "。")) key(label).performClick()
        key("退格").performClick()
        assertEquals(
            listOf("clear", "space", "enter", "keyboard", "punctuation ,", "punctuation .", "backspace"),
            actions
        )
    }

    @Test
    fun holdingBackspaceRepeatsUntilReleased() {
        actions.clear()
        Robolectric.buildActivity(Activity::class.java).setup().get().setContentView(panel)
        shadowOf(Looper.getMainLooper()).idle()
        actions.clear()
        val backspace = key("退格")
        touch(backspace, MotionEvent.ACTION_DOWN, 1f, 1f)
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        val held = actions.size
        assertTrue(held > 2)
        touch(backspace, MotionEvent.ACTION_UP, 1f, 1f)
        shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        assertEquals(held, actions.size)
        assertEquals(listOf("backspace"), actions.distinct())
    }

    private fun show(notice: HandwritingNotice?) = panel.render(HandwritingState(emptyList(), emptyList(), notice))

    @Test
    fun eachProblemShowsItsMessageAndWayOut() {
        actions.clear()
        show(HandwritingNotice.ModelMissing(ModelDownload(18_680_168, R.string.credit_tegaki, R.string.licence_lgpl)))
        assertTrue(visibleText().any { "需要下载手写模型" in it && "19 MB" in it && "LGPL-2.1" in it && "Tegaki" in it })
        key("下载").performClick()
        key("导入").performClick()
        show(HandwritingNotice.ModelBroken)
        assertTrue("模型无法加载" in visibleText())
        key("重新下载").performClick()
        show(HandwritingNotice.Unavailable)
        assertTrue("此设备无法使用手写" in visibleText())
        key("切换输入法").performClick()
        assertEquals(listOf("DOWNLOAD", "IMPORT", "REDOWNLOAD", "SWITCH_INPUT_METHOD"), actions)
    }

    @Test
    fun plainNoticesHaveNoButtonsAndDisappearWhenResolved() {
        for ((notice, text) in listOf(
            HandwritingNotice.NoResult to "未识别到内容",
            HandwritingNotice.Failed to "识别失败",
            HandwritingNotice.TooManyStrokes to "笔画过多",
            HandwritingNotice.Downloading(0.25f) to "正在下载手写模型 25%"
        )) {
            show(notice)
            assertTrue(text in visibleText())
            assertTrue("下载" !in visibleText())
        }
        show(null)
        assertTrue("正在下载手写模型 25%" !in visibleText())
    }
}
