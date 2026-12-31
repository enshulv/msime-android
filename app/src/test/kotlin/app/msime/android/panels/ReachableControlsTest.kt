package app.msime.android.panels

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import app.msime.android.R
import app.msime.android.clipboard.ClipboardPanel
import app.msime.android.core.MenuPanel
import app.msime.android.core.PanelView
import app.msime.android.theme.ThemeManager
import app.msime.android.theme.Ui
import com.google.android.material.appbar.MaterialToolbar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val PANEL_WIDTH = 411
private const val PANEL_HEIGHT = 280
private const val REACHABLE = 44
private const val READABLE = 4.5

private val CARD = ClipboardPanel.Card("甲", pinned = false, selected = false)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-mdpi")
class ReachableControlsTest {
    private val context: Context
        get() = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_Msime)

    private fun descendants(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(descendants(view.getChildAt(i)))
    }

    private fun laidOut(view: View, height: Int = PANEL_HEIGHT): View {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(PANEL_WIDTH, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, PANEL_WIDTH, height)
        return view
    }

    private fun label(root: View, text: String): TextView =
        descendants(root).filterIsInstance<TextView>().first { it.text.toString() == text }

    private fun assertReachable(root: View, vararg texts: String) {
        for (text in texts) {
            val view = label(root, text)
            assertTrue("$text ${view.width}x${view.height}", view.height >= REACHABLE && view.width >= REACHABLE)
        }
    }

    private fun assertPill(view: View) {
        val padding = android.graphics.Rect()
        view.background.getPadding(padding)
        assertEquals(34, view.height - padding.top - padding.bottom)
    }

    private fun emojiPanel() = UnifiedPanelView(context) {}.also {
        it.select(PanelTab.EMOJI)
        it.showGrid(listOf("表情", "人物"), 0, listOf("a"))
        laidOut(it)
    }

    @Test
    fun theEmojiPanelTabsAndBottomKeysAreTallEnoughToTap() {
        val panel = emojiPanel()
        assertPill(label(panel, "表情"))
        assertReachable(panel, "ABC", "删除")
        for (name in listOf("最近使用", "表情", "人物")) {
            val view = label(panel, name)
            assertTrue("$name ${view.width}x${view.height}", view.height >= 40 && view.width >= REACHABLE)
        }
    }

    @Test
    fun theClipboardHeaderIsTallEnoughToTap() {
        val panel = ClipboardPanel(context)
        panel.show(
            ClipboardPanel.Page(
                ClipboardPanel.Tab.HISTORY,
                ClipboardPanel.Content.Cards(listOf(CARD)),
                manageable = true
            )
        )
        assertReachable(laidOut(panel), "剪贴板", "常用语", "管理", "甲")
        assertPill(label(panel, "剪贴板"))
    }

    @Test
    fun theButtonThatTurnsTheClipboardOnIsNotCutAtALargeFont() {
        RuntimeEnvironment.setFontScale(1.3f)
        val panel = ClipboardPanel(context)
        panel.show(ClipboardPanel.Page(ClipboardPanel.Tab.HISTORY, ClipboardPanel.Content.Off, manageable = false))
        laidOut(panel, 190)
        val button = label(panel, context.getString(R.string.clipboard_turn_on))
        val needed = button.layout.height + button.paddingTop + button.paddingBottom
        assertTrue("${button.height} < $needed", button.height >= needed)
    }

    @Test
    fun theMenuCollapseAndTheToolbarEditorActionsAreTallEnoughToTap() {
        assertReachable(laidOut(MenuPanel(context)), "收起")
        val editor = ToolbarEditorView(context).also {
            it.show(ToolbarOrder.of(emptyList(), ToolbarRules(emptyList(), 5)))
        }
        assertReachable(laidOut(editor), "完成", "恢复默认")
    }

    @Test
    fun thePickerBottomRowKeepsItsHeight() {
        val panel = PanelView(context)
        laidOut(panel)
        assertEquals(50, label(panel, "ABC").parent.let { (it as View).height })
    }

    private fun assertInactiveCategoryReadable() {
        val failures = ThemeManager.KEYBOARD_THEME_IDS.mapNotNull { id ->
            ThemeManager.setKeyboardTheme(context, id)
            val panel = emojiPanel()
            val text = label(panel, "人物").currentTextColor
            val background = ThemeManager.keyboardPalette(panel.context).keyboardColor
            val alpha = Color.alpha(text) / 255f
            fun mixed(channel: (Int) -> Int) = Math.round(channel(text) * alpha + channel(background) * (1 - alpha))
            val seen = Color.rgb(mixed(Color::red), mixed(Color::green), mixed(Color::blue))
            val pair = listOf(Color.luminance(seen), Color.luminance(background)).sortedDescending()
            val ratio = (pair[0] + 0.05) / (pair[1] + 0.05)
            "$id $ratio".takeIf { ratio < READABLE }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun anUnselectedCategoryNameIsReadableInTheLight() = assertInactiveCategoryReadable()

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-night-mdpi")
    fun anUnselectedCategoryNameIsReadableInTheDark() = assertInactiveCategoryReadable()

    private fun assertMenuTileNamesReadable() {
        val failures = ThemeManager.KEYBOARD_THEME_IDS.mapNotNull { id ->
            ThemeManager.setKeyboardTheme(context, id)
            val panel = MenuPanel(context)
            panel.setItems(listOf(MenuPanel.Item("完整名字", "说明", R.drawable.ic_settings, "短名") {}))
            val palette = ThemeManager.keyboardPalette(panel.context)
            val window = ColorUtils.compositeColors(palette.backgroundColor, Color.BLACK)
            val behind = ColorUtils.compositeColors(palette.keyboardColor, window)
            val ink = ColorUtils.compositeColors(label(panel, "短名").currentTextColor, behind)
            val ratio = ColorUtils.calculateContrast(ink, behind)
            "$id $ratio".takeIf { ratio < READABLE }
        }
        assertEquals(emptyList<String>(), failures)
    }

    @Test
    fun theNamesUnderTheMenuTilesAreReadableInTheLight() = assertMenuTileNamesReadable()

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-w411dp-h891dp-night-mdpi")
    fun theNamesUnderTheMenuTilesAreReadableInTheDark() = assertMenuTileNamesReadable()

    @Test
    fun theBackArrowOfAPageHasAName() {
        assertEquals(context.getString(R.string.back), MaterialToolbar(context).navigationContentDescription)
    }

    private fun flag(attribute: Int): Boolean {
        val value = TypedValue()
        assertTrue(context.theme.resolveAttribute(attribute, value, true))
        return value.data != 0
    }

    @Test
    fun lightPagesAskForDarkSystemIcons() {
        assertTrue(flag(android.R.attr.windowLightStatusBar))
        assertTrue(flag(android.R.attr.windowLightNavigationBar))
    }

    @Test
    @Config(sdk = [34], qualifiers = "zh-rCN-night")
    fun darkPagesAskForLightSystemIcons() {
        assertTrue(!flag(android.R.attr.windowLightStatusBar))
        assertTrue(!flag(android.R.attr.windowLightNavigationBar))
    }

    @Test
    fun aLongValueCannotTakeTheRoomOfItsTitle() {
        val parent = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val value = Ui.valueRow(
            parent,
            context,
            "识别接口地址",
            "wss://openspeech.bytedance.com/api/v3/sauc/bigmodel_async",
            null
        )
        assertTrue("${value.maxWidth}", value.maxWidth <= PANEL_WIDTH / 2)
    }

    @Test
    fun aSwitchStandsApartFromItsExplanation() {
        val row = Ui.switchRow(context, "诊断日志", "记事件名、耗时、计数、错误码、机型、系统版本和联网请求的主机名", false) {}
        laidOut(row, 100)
        val texts = row.getChildAt(0)
        val toggle = row.getChildAt(1)
        assertTrue("${texts.right} ${toggle.left}", toggle.left - texts.right >= 12)
    }
}
