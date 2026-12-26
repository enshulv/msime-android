/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import app.msime.android.R
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.keyboard.CandidateStyle
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView
import app.msime.android.keyboard.KeyboardView
import app.msime.android.keyboard.OneHanded
import app.msime.android.keyboard.OneHandedFrame
import app.msime.android.keyboard.SwipeTable
import app.msime.android.keyboard.TopRowHeight
import app.msime.android.panels.ToolbarEditorView
import app.msime.android.panels.ToolbarOrder
import app.msime.android.panels.ToolbarRules
import app.msime.android.panels.ToolbarTool
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.CandidateStyleSettings
import app.msime.android.settings.PunctuationLock
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import app.msime.android.theme.ThemeManager

class KeyboardChrome(
    private val settings: SettingsStore,
    private val engine: () -> MsimeEngine,
    private val host: Host
) {
    interface Host {
        fun ready(): Boolean

        fun refresh()

        fun openMenu()

        fun openSettings()

        fun softKeysShown(): Boolean

        fun openToolbarSettings()

        fun openDictionary()

        fun openClipboard()

        fun openEmoji()

        fun openSymbols()

        fun closePanels()

        fun hideKeyboard()
    }

    private class Views(root: View) {
        val context: Context = root.context
        val frame: OneHandedFrame = root.findViewById(R.id.one_handed_frame)
        val panelRoot: View = root.findViewById(R.id.panel_root)
        val topStrip: View = root.findViewById(R.id.top_strip)
        val toolbar: ToolbarView = root.findViewById(R.id.toolbar)
        val editor: ToolbarEditorView = root.findViewById(R.id.toolbar_editor)
        val candidates: CandidateView = root.findViewById(R.id.candidate_view)
        val expanded: ExpandedCandidateView = root.findViewById(R.id.expanded_container)
        val keyboard: KeyboardView = root.findViewById(R.id.keyboard_view)
        val chip: View = root.findViewById(R.id.preedit_chip)
    }

    private val toolbarSettings = ToolbarSettings(settings)
    private val styleSettings = CandidateStyleSettings(settings)
    private val rules =
        ToolbarRules(SettingKeys.AndroidToolbarItems.DEFAULT, SettingKeys.AndroidToolbarItems.MAX_ITEMS)
    private var views: Views? = null
    private var swipeApplies = false

    private val oneHanded: OneHanded
        get() = OneHanded.of(toolbarSettings.oneHanded())

    fun attach(root: View) {
        val attached = Views(root)
        views = attached
        attached.frame.onChange = ::setOneHanded
        attached.toolbar.listener = object : ToolbarView.Listener {
            override fun onMenu() = host.openMenu()

            override fun onTool(tool: ToolbarTool) = use(tool)

            override fun onEdit() = openEditor()
        }
        attached.editor.listener = object : ToolbarEditorView.Listener {
            override fun onChanged(ids: List<String>) {
                toolbarSettings.setToolbarItems(ids)
                showToolbar()
            }

            override fun onFull() = toast(attached.context.getString(R.string.toolbar_full))

            override fun onDone() {
                closeEditor()
            }
        }
        apply()
    }

    fun apply() {
        val current = views ?: return
        val metrics = current.context.resources.displayMetrics
        val rowHeight = TopRowHeight.pixels(
            toolbarSettings.candidateBarHeightPercent(),
            metrics.heightPixels,
            metrics.density
        )
        current.topStrip.layoutParams = current.topStrip.layoutParams.apply { height = rowHeight }
        current.editor.rowHeight = rowHeight
        val style = CandidateStyle(
            fontSizeSp = styleSettings.fontSizeSp(),
            textColor = styleSettings.textColor(),
            firstTextColor = styleSettings.firstTextColor(),
            firstBackground = styleSettings.firstBackground(),
            swipePaging = styleSettings.swipePaging()
        )
        current.candidates.style = style
        current.expanded.style = style
        applyOneHanded(current)
        showToolbar()
    }

    fun applySwipeSymbols(pinyinLetters: Boolean) {
        swipeApplies = pinyinLetters
        val table = if (pinyinLetters) toolbarSettings.pinyinSwipeSymbols() else emptyMap()
        views?.keyboard?.setSwipeSymbols(
            SwipeTable(table),
            flag(SettingKeys.AndroidChinesePunctuation.STORAGE, SettingKeys.AndroidChinesePunctuation.DEFAULT),
            flag(SettingKeys.AndroidFullWidth.STORAGE, SettingKeys.AndroidFullWidth.DEFAULT)
        )
    }

    fun closeEditor(): Boolean {
        val current = views ?: return false
        if (current.editor.visibility != View.VISIBLE) return false
        current.editor.visibility = View.GONE
        current.panelRoot.visibility = View.VISIBLE
        return true
    }

    fun menuItems(rebuild: () -> Unit, panels: List<MenuPanel.Item>): List<MenuPanel.Item> {
        val chinesePunctuation =
            flag(SettingKeys.AndroidChinesePunctuation.STORAGE, SettingKeys.AndroidChinesePunctuation.DEFAULT)
        val fullWidth = flag(SettingKeys.AndroidFullWidth.STORAGE, SettingKeys.AndroidFullWidth.DEFAULT)
        val traditional = flag(SettingKeys.InputCharacterSet.STORAGE, SettingKeys.InputCharacterSet.DEFAULT)
        fun toggle(title: String, summary: String, tool: ToolbarTool) = MenuPanel.Item(title, summary) {
            use(tool)
            rebuild()
        }
        val before = listOf(
            toggle(if (chinesePunctuation) "中文标点" else "英文标点", "点击切换中 / 英文标点", ToolbarTool.PUNCT),
            toggle(if (fullWidth) "全角字符" else "半角字符", "点击切换全角 / 半角", ToolbarTool.WIDTH),
            toggle(if (traditional) "繁体输出" else "简体输出", "点击切换简 / 繁体", ToolbarTool.TRAD),
            MenuPanel.Item("符号", "标点 / 数学 / 序号 / 箭头…", host::openSymbols),
            MenuPanel.Item("表情", "Emoji / 最近使用", host::openEmoji),
            MenuPanel.Item("剪贴板", "历史记录 · 置顶 · 清空", host::openClipboard)
        )
        val after = listOf(
            MenuPanel.Item("单手模式", "键盘收窄靠向一侧") {
                host.closePanels()
                use(ToolbarTool.ONE_HANDED)
            },
            MenuPanel.Item("编辑工具栏", "选择并排列工具栏按钮", ::openEditor),
            MenuPanel.Item("用户词库与短语", "管理词条与快捷短语", host::openDictionary),
            MenuPanel.Item("设置", "布局 · 主题 · 键盘交互 · 模糊音", host::openSettings)
        )
        return before + panels + after
    }

    fun shortcut(action: String) {
        ToolbarTool.of(action)?.let(::use)
    }

    private fun use(tool: ToolbarTool) {
        when (tool) {
            ToolbarTool.SETTINGS -> host.openSettings()

            ToolbarTool.DICTIONARY -> host.openDictionary()

            ToolbarTool.CLIPBOARD -> host.openClipboard()

            ToolbarTool.EMOJI -> host.openEmoji()

            ToolbarTool.SYMBOLS -> host.openSymbols()

            ToolbarTool.HIDE -> host.hideKeyboard()

            ToolbarTool.ONE_HANDED -> setOneHanded(oneHanded.toggled())

            ToolbarTool.TRAD -> {
                val on = flip(SettingKeys.InputCharacterSet.STORAGE, SettingKeys.InputCharacterSet.DEFAULT)
                engine().setOption(MsimeEngine.OPT_TRADITIONAL, on)
                toast(if (on) "繁体输出" else "简体输出")
                host.refresh()
            }

            ToolbarTool.PUNCT -> {
                if (PunctuationLock.of(settings) != PunctuationLock.FOLLOW) return toast("标点已锁定")
                val on = flip(
                    SettingKeys.AndroidChinesePunctuation.STORAGE,
                    SettingKeys.AndroidChinesePunctuation.DEFAULT
                )
                engine().setOption(MsimeEngine.OPT_CHINESE_PUNCTUATION, on)
                toast(if (on) "中文标点" else "英文标点")
                applySwipeSymbols(swipeApplies)
            }

            ToolbarTool.WIDTH -> {
                val on = flip(SettingKeys.AndroidFullWidth.STORAGE, SettingKeys.AndroidFullWidth.DEFAULT)
                engine().setOption(MsimeEngine.OPT_FULL_WIDTH, on)
                toast(if (on) "全角" else "半角")
                applySwipeSymbols(swipeApplies)
            }
        }
    }

    private fun openEditor() {
        val current = views ?: return
        if (!host.softKeysShown()) return host.openToolbarSettings()
        if (!host.ready()) return
        if (engine().composing()) return toast(current.context.getString(R.string.toolbar_edit_composing))
        host.closePanels()
        current.editor.show(order())
        current.panelRoot.visibility = View.INVISIBLE
        current.editor.visibility = View.VISIBLE
    }

    private fun order() = ToolbarOrder.of(toolbarSettings.toolbarItems(), rules)

    private fun setOneHanded(mode: OneHanded) {
        toolbarSettings.setOneHanded(mode.value)
        val current = views ?: return
        applyOneHanded(current)
        showToolbar()
    }

    private fun applyOneHanded(current: Views) {
        val mode = oneHanded
        current.frame.mode = mode
        val metrics = current.context.resources.displayMetrics
        val chipParams = current.chip.layoutParams as ViewGroup.MarginLayoutParams
        chipParams.leftMargin = mode.keyColumn(metrics.widthPixels, metrics.density).left
        current.chip.layoutParams = chipParams
    }

    private fun showToolbar() {
        val current = views ?: return
        current.toolbar.show(
            order().tools,
            ThemeManager.keyboardPalette(current.context).candidateText,
            if (oneHanded == OneHanded.OFF) emptySet() else setOf(ToolbarTool.ONE_HANDED)
        )
    }

    private fun flag(key: String, default: Boolean): Boolean = settings.getBool(key, default)

    private fun flip(key: String, default: Boolean): Boolean {
        val on = !flag(key, default)
        settings.setBool(key, on)
        return on
    }

    private fun toast(text: String) {
        val context = views?.context ?: return
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }
}
