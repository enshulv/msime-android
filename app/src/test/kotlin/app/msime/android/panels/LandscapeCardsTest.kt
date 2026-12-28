package app.msime.android.panels

import android.content.Context
import android.graphics.Rect
import android.graphics.drawable.InsetDrawable
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ScrollView
import android.widget.TextView
import app.msime.android.R
import app.msime.android.core.MenuPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val WIDE = 866
private const val LOW = 174

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w866dp-h411dp-land-mdpi")
class LandscapeCardsTest {
    private val context: Context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)

    private fun <T : ViewGroup> laidOut(view: T, width: Int = WIDE, height: Int = LOW): T {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        return view
    }

    private fun shown(view: View): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(shown(view.getChildAt(i)))
    }

    private fun key(root: ViewGroup, label: String): Rect {
        val view = shown(root).filterIsInstance<TextView>().first { it.text.toString() == label }
        val face = Rect(0, 0, view.width, view.height)
        val inset = Rect()
        (view.background as? InsetDrawable)?.getPadding(inset)
        face.set(inset.left, inset.top, view.width - inset.right, view.height - inset.bottom)
        return face.also { root.offsetDescendantRectToMyCoords(view, it) }
    }

    private fun assertTappable(root: ViewGroup, vararg labels: String) {
        for (label in labels) {
            val place = key(root, label)
            assertTrue("$label $place", place.height() >= 43 && place.width() >= 44)
            assertTrue("$label $place", place.bottom <= root.height && place.right <= root.width)
        }
    }

    private fun handwriting(width: Int = WIDE, height: Int = LOW) = laidOut(HandwritingPanel(context), width, height)

    private val handwritingKeys =
        arrayOf("退格", "清空", "回车", "键盘", "，", "空格", "。", "？", "！")

    @Test
    fun everyHandwritingKeyIsTappableAtTheLowestHeight() = assertTappable(handwriting(), *handwritingKeys)

    @Test
    fun theWritingKeysRunDownTheWholeSide() {
        val panel = handwriting()
        assertEquals(LOW - 2, key(panel, "回车").bottom)
        assertTrue("${key(panel, "！")}", key(panel, "！").right <= key(panel, "回车").left)
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun uprightHandwritingKeepsItsBottomRowUnderTheSideKeys() {
        val panel = handwriting(411, 250)
        assertEquals(411 - 2, key(panel, "！").right)
        assertEquals(198 - 2, key(panel, "回车").bottom)
    }

    private fun voice(model: VoicePanelModel) = VoicePanelView(context).also {
        it.render(model)
        laidOut(it)
    }

    private val listening = VoicePanelModel(status = "正在听", text = "今天", showCancel = true, showDone = true)

    @Test
    fun theVoiceButtonsStayInsideTheKeyArea() {
        assertTappable(voice(listening), "取消", "完成")
        assertTappable(voice(listening.copy(locked = true)), "取消", "完成")
        assertTappable(voice(listening.copy(holding = true, lockOffered = true)), "取消", "完成")
    }

    @Test
    fun whatIsHeardStaysOnScreenWhileTheHoldingHintsShow() {
        val panel = voice(listening.copy(holding = true, lockOffered = true))
        val heard = key(panel, "今天")
        assertTrue("$heard", heard.height() >= 20)
        for (label in arrayOf("左滑取消", "上滑锁定")) {
            val hint = key(panel, label)
            assertTrue("$label $hint", hint.height() > 0 && hint.bottom <= LOW && hint.right <= WIDE)
        }
    }

    private fun menu(width: Int, height: Int): Pair<GridLayout, ScrollView> {
        val panel = MenuPanel(context)
        panel.setItems(List(12) { MenuPanel.Item("功能$it", "一句很长的说明文字 / 第二段 / 第三段") {} })
        laidOut(panel, width, height)
        val scroll = shown(panel).filterIsInstance<ScrollView>().first()
        return scroll.getChildAt(0) as GridLayout to scroll
    }

    private fun textHeight(card: View) = shown(card).filterIsInstance<TextView>().sumOf { it.height }

    @Test
    fun aWideSidewaysMenuSpendsLittleButTheTextOnEachOfItsFourColumns() {
        val (grid, scroll) = menu(WIDE, LOW)
        val first = grid.getChildAt(0)
        val below = grid.getChildAt(4)
        assertEquals(4, grid.columnCount)
        assertEquals(first.left, below.left)
        assertTrue("${first.top}", first.top <= 4)
        assertTrue("${below.top - first.bottom}", below.top - first.bottom <= 4)
        assertTrue("${first.height} ${textHeight(first)}", first.height - textHeight(first) <= 4)
        assertTrue("${first.height}", first.height >= 43)
        assertTrue(grid.height > scroll.height)
    }

    @Test
    fun aNarrowSidewaysMenuKeepsTwoColumns() = assertEquals(2, menu(360, LOW).first.columnCount)

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
    fun theUprightMenuKeepsItsTwoTallColumns() {
        val (grid, _) = menu(411, 300)
        assertEquals(2, grid.columnCount)
        assertTrue("${grid.getChildAt(0).height}", grid.getChildAt(0).height >= 64)
    }
}
