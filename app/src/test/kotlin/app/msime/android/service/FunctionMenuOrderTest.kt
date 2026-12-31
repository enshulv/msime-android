package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import app.msime.android.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class FunctionMenuOrderTest {
    private fun views(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(views(view.getChildAt(i)))
    }

    @Test
    fun everyFunctionIsThereWithAnIconAndTheCommonOnesComeFirst() {
        val keyboard = ServiceHarness()
        keyboard.openMenuPanel()

        val tiles = views(keyboard.menuPanel)
            .filterIsInstance<ViewGroup>()
            .filter { it.isClickable && views(it).any { child -> child is ImageView } }
            .toList()
        val names = tiles.map { tile -> views(tile).filterIsInstance<TextView>().single().text.toString() }

        assertEquals(listOf("剪贴板", "表情", "符号"), names.take(3))
        assertEquals(
            setOf(
                "剪贴板", "表情", "符号", "手写", "设置", "单手模式", "简体", "中文标点", "半角", "快捷模式",
                "词库与短语", "切换键盘", "调整键盘"
            ),
            names.toSet()
        )
        assertEquals("词库与短语", names.last())
    }

    private fun ServiceHarness.described(name: String) =
        views(menuPanel).single { it.contentDescription?.toString()?.substringBefore('，') == name }

    @Test
    fun theHeaderTakesThePlaceOfTheToolbarWithBackAndEdit() {
        val keyboard = ServiceHarness()
        keyboard.openMenuPanel()
        assertEquals(View.GONE, keyboard.rootView.findViewById<View>(R.id.toolbar).visibility)

        keyboard.described("返回").performClick()
        assertEquals(View.VISIBLE, keyboard.rootView.findViewById<View>(R.id.toolbar).visibility)
        assertFalse(keyboard.menuPanel.isShown)

        keyboard.openMenuPanel()
        keyboard.described("编辑工具栏").performClick()
        assertEquals(View.VISIBLE, keyboard.rootView.findViewById<View>(R.id.toolbar_editor).visibility)
    }

    @Test
    fun aListOpenedFromTheMenuGoesBackToTheMenu() {
        val keyboard = ServiceHarness()
        for (entry in listOf("切换键盘", "快捷模式")) {
            keyboard.openMenuPanel()
            keyboard.described(entry).performClick()
            assertEquals(View.GONE, keyboard.described("编辑工具栏").visibility)
            keyboard.described("返回").performClick()
            assertEquals(View.VISIBLE, keyboard.described("编辑工具栏").visibility)
            assertTrue(keyboard.described(entry).isClickable)
        }
    }

    @Test
    fun aSwitchThatIsOnIsLit() {
        val keyboard = ServiceHarness()
        keyboard.openMenuPanel()
        assertFalse(keyboard.described("半角字符").isSelected)
        keyboard.described("半角字符").performClick()
        assertTrue(keyboard.described("全角字符").isSelected)
    }
}
