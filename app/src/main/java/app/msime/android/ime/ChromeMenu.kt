/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.R
import app.msime.android.core.MenuPanel
import app.msime.android.home.toolStates
import app.msime.android.panels.ToolDrawable
import app.msime.android.panels.ToolbarTool
import app.msime.android.panels.face
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.ToolbarSettings

class ChromeMenu(
    private val settings: SettingsStore,
    private val host: KeyboardChrome.Host,
    private val tools: ChromeTools,
    private val toolbar: ChromeToolbar
) {
    private var context: Context? = null

    fun attach(context: Context) {
        this.context = context
    }

    fun items(rebuild: () -> Unit, panels: List<MenuPanel.Item>): List<MenuPanel.Item> {
        val states = ToolbarSettings(settings).toolStates()
        val chinesePunctuation = states.chinesePunctuation
        val fullWidth = states.fullWidth
        val traditional = states.traditional
        fun item(title: Int, hint: Int, icon: Int, label: Int = title, action: () -> Unit) =
            MenuPanel.Item(text(title), text(hint), icon, text(label), action = action)
        fun drawing(tool: ToolbarTool) = ToolDrawable(checkNotNull(context), tool.face(states).icon)
        fun item(title: Int, hint: Int, tool: ToolbarTool, label: Int = title, action: () -> Unit) =
            MenuPanel.Item(text(title), text(hint), label = text(label), drawing = drawing(tool), action = action)
        fun toggle(title: Int, hint: Int, tool: ToolbarTool, label: Int = title) = item(title, hint, tool, label) {
            tools.use(tool)
            rebuild()
        }
        val before = listOf(
            item(R.string.chrome_clipboard, R.string.chrome_clipboard_hint, ToolbarTool.CLIPBOARD) {
                host.openClipboard()
            },
            item(R.string.chrome_emoji, R.string.chrome_emoji_hint, ToolbarTool.EMOJI) { host.openEmoji() },
            item(R.string.chrome_symbols, R.string.chrome_symbols_hint, ToolbarTool.SYMBOLS) {
                host.openSymbols()
            },
            item(R.string.tool_keyboards, R.string.chrome_keyboards_hint, ToolbarTool.KEYBOARD) {
                host.openKeyboardSwitcher()
            },
            item(R.string.chrome_settings, R.string.chrome_settings_hint, ToolbarTool.SETTINGS) {
                host.openSettings()
            },
            item(R.string.chrome_one_handed, R.string.chrome_one_handed_hint, ToolbarTool.ONE_HANDED) {
                host.closePanels()
                tools.use(ToolbarTool.ONE_HANDED)
            },
            item(R.string.tool_resize, R.string.chrome_resize_hint, ToolbarTool.RESIZE) {
                host.closePanels()
                tools.use(ToolbarTool.RESIZE)
            },
            toggle(
                if (traditional) R.string.chrome_traditional else R.string.chrome_simplified,
                R.string.chrome_script_hint,
                ToolbarTool.TRAD,
                if (traditional) R.string.chrome_traditional_label else R.string.chrome_simplified_label
            ),
            toggle(
                if (chinesePunctuation) R.string.chrome_chinese_punctuation else R.string.chrome_english_punctuation,
                R.string.chrome_punctuation_hint,
                ToolbarTool.PUNCT
            ),
            toggle(
                if (fullWidth) R.string.chrome_full_width else R.string.chrome_half_width,
                R.string.chrome_width_hint,
                ToolbarTool.WIDTH,
                if (fullWidth) R.string.chrome_full_width_on else R.string.chrome_half_width_on
            )
        )
        val after = listOf(
            item(
                R.string.chrome_dictionary,
                R.string.chrome_dictionary_hint,
                ToolbarTool.DICTIONARY,
                R.string.chrome_dictionary_label
            ) { host.openDictionary() },
            item(
                R.string.chrome_edit_toolbar,
                R.string.chrome_edit_toolbar_hint,
                R.drawable.ic_tool_edit,
                R.string.chrome_edit_toolbar_label
            ) { toolbar.openEditor() },
            item(R.string.chrome_hide, R.string.chrome_hide_hint, ToolbarTool.HIDE) {
                host.closePanels()
                tools.use(ToolbarTool.HIDE)
            }
        )
        return before + panels + after
    }

    private fun text(id: Int): String = checkNotNull(context).getString(id)
}
