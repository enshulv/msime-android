/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import app.msime.android.R
import app.msime.android.core.MenuPanel
import app.msime.android.core.MsimeEngine
import app.msime.android.engine.typesPinyinLetters
import app.msime.android.home.ToolbarSettingsActivity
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
import app.msime.android.settings.BooleanSetting
import app.msime.android.settings.CandidateStyleSettings
import app.msime.android.settings.PunctuationLock
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings
import app.msime.android.settings.read
import app.msime.android.theme.ThemeManager

class KeyboardChrome(
    private val settings: SettingsStore,
    private val engine: () -> MsimeEngine,
    private val host: Host,
    private val softKeys: () -> Boolean
) {
    interface Host {
        fun ready(): Boolean

        fun refresh()

        fun openMenu()

        fun openSettings()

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
    private var chineseKeys = false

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

    fun applySwipeSymbolsFor(keyboardType: Int, mode: Int) {
        val pinyin = settings.chosenScheme()?.engine?.typesPinyinLetters == true
        chineseKeys = mode == MsimeEngine.MODE_CHINESE
        applySwipeSymbols(keyboardType == SettingsStore.KEYBOARD_26 && chineseKeys && pinyin)
    }

    private fun applySwipeSymbols(pinyinLetters: Boolean) {
        swipeApplies = pinyinLetters
        val table = if (pinyinLetters) toolbarSettings.pinyinSwipeSymbols() else emptyMap()
        views?.keyboard?.setSwipeSymbols(
            SwipeTable(table),
            chineseKeys && chinesePunctuation(),
            chineseKeys && flag(SettingKeys.AndroidFullWidth)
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
        val chinesePunctuation = chinesePunctuation()
        val fullWidth = flag(SettingKeys.AndroidFullWidth)
        val traditional = flag(SettingKeys.InputCharacterSet)
        fun toggle(title: String, summary: String, tool: ToolbarTool) = MenuPanel.Item(title, summary) {
            use(tool)
            rebuild()
        }
        val before = listOf(
            toggle(
                text(
                    if (chinesePunctuation) R.string.chrome_chinese_punctuation else R.string.chrome_english_punctuation
                ),
                text(R.string.chrome_punctuation_hint),
                ToolbarTool.PUNCT
            ),
            toggle(
                text(if (fullWidth) R.string.chrome_full_width else R.string.chrome_half_width),
                text(R.string.chrome_width_hint),
                ToolbarTool.WIDTH
            ),
            toggle(
                text(if (traditional) R.string.chrome_traditional else R.string.chrome_simplified),
                text(R.string.chrome_script_hint),
                ToolbarTool.TRAD
            ),
            MenuPanel.Item(text(R.string.chrome_symbols), text(R.string.chrome_symbols_hint), host::openSymbols),
            MenuPanel.Item(text(R.string.chrome_emoji), text(R.string.chrome_emoji_hint), host::openEmoji),
            MenuPanel.Item(text(R.string.chrome_clipboard), text(R.string.chrome_clipboard_hint), host::openClipboard)
        )
        val after = listOf(
            MenuPanel.Item(text(R.string.chrome_one_handed), text(R.string.chrome_one_handed_hint)) {
                host.closePanels()
                use(ToolbarTool.ONE_HANDED)
            },
            MenuPanel.Item(text(R.string.chrome_edit_toolbar), text(R.string.chrome_edit_toolbar_hint), ::openEditor),
            MenuPanel.Item(
                text(R.string.chrome_dictionary),
                text(R.string.chrome_dictionary_hint),
                host::openDictionary
            ),
            MenuPanel.Item(text(R.string.chrome_settings), text(R.string.chrome_settings_hint), host::openSettings)
        )
        return before + panels + after
    }

    private fun openAiAccount() {
        val context = views?.context ?: return
        context.startActivity(
            Intent(ACTION_AI_ACCOUNT).setPackage(context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun shortcut(action: String) {
        when (action) {
            "trad" -> use(ToolbarTool.TRAD)
            "punct" -> use(ToolbarTool.PUNCT)
            "width" -> use(ToolbarTool.WIDTH)
        }
    }

    private fun use(tool: ToolbarTool) {
        when (tool) {
            ToolbarTool.SETTINGS -> host.openSettings()

            ToolbarTool.DICTIONARY -> host.openDictionary()

            ToolbarTool.AI -> openAiAccount()

            ToolbarTool.CLIPBOARD -> host.openClipboard()

            ToolbarTool.EMOJI -> host.openEmoji()

            ToolbarTool.SYMBOLS -> host.openSymbols()

            ToolbarTool.HIDE -> host.hideKeyboard()

            ToolbarTool.ONE_HANDED -> setOneHanded(oneHanded.toggled())

            ToolbarTool.TRAD -> {
                val on = flip(SettingKeys.InputCharacterSet)
                engine().writeTraditional(on)
                notice(if (on) R.string.chrome_traditional else R.string.chrome_simplified)
                host.refresh()
            }

            ToolbarTool.PUNCT -> togglePunctuation()

            ToolbarTool.WIDTH -> {
                val on = flip(SettingKeys.AndroidFullWidth)
                engine().writeFullWidth(on)
                notice(if (on) R.string.chrome_full_width_on else R.string.chrome_half_width_on)
                applySwipeSymbols(swipeApplies)
            }
        }
    }

    private fun chinesePunctuation(): Boolean = PunctuationLock.of(settings).chinese(
        flag(SettingKeys.AndroidChinesePunctuation)
    )

    private fun togglePunctuation() {
        if (PunctuationLock.of(settings) != PunctuationLock.FOLLOW) {
            notice(R.string.punctuation_locked)
            return
        }
        val on = flip(SettingKeys.AndroidChinesePunctuation)
        engine().writeChinesePunctuation(on)
        notice(if (on) R.string.chrome_chinese_punctuation else R.string.chrome_english_punctuation)
        applySwipeSymbols(swipeApplies)
    }

    private fun openEditor() {
        val current = views ?: return
        if (!softKeys()) return current.context.startScreen(ToolbarSettingsActivity::class.java)
        if (!host.ready() || engine().composing()) return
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

    private fun flag(setting: BooleanSetting): Boolean = settings.read(setting)

    private fun flip(setting: BooleanSetting): Boolean {
        val on = !flag(setting)
        settings.setBool(setting.storage, on)
        return on
    }

    private fun text(id: Int): String = checkNotNull(views).context.getString(id)

    private fun notice(id: Int) {
        val context = views?.context ?: return
        toast(context.getString(id))
    }

    private fun toast(text: String) {
        val context = views?.context ?: return
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    private companion object {
        const val ACTION_AI_ACCOUNT = "app.msime.android.action.AI_ACCOUNT"
    }
}
