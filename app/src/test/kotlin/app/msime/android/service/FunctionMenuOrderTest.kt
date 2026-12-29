package app.msime.android.service

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import org.junit.Assert.assertEquals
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
                "词库与短语", "工具栏", "收起键盘", "切换键盘", "调整键盘"
            ),
            names.toSet()
        )
        assertEquals("收起键盘", names.last())
    }
}
