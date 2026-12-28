/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.Context
import app.msime.android.R
import app.msime.android.core.MenuPanel
import app.msime.android.panels.ToolbarTool
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read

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
        val chinesePunctuation = settings.showsChinesePunctuation()
        val fullWidth = settings.read(SettingKeys.AndroidFullWidth)
        val traditional = settings.read(SettingKeys.InputCharacterSet)
        fun item(title: Int, hint: Int, icon: Int, label: Int = title, action: () -> Unit) =
            MenuPanel.Item(text(title), text(hint), icon, text(label), action)
        fun toggle(title: Int, hint: Int, tool: ToolbarTool, label: Int = title) = item(title, hint, tool.icon, label) {
            tools.use(tool)
            rebuild()
        }
        val before = listOf(
            item(R.string.chrome_clipboard, R.string.chrome_clipboard_hint, R.drawable.ic_clipboard) {
                host.openClipboard()
            },
            item(R.string.chrome_emoji, R.string.chrome_emoji_hint, R.drawable.ic_material_mood) { host.openEmoji() },
            item(R.string.chrome_symbols, R.string.chrome_symbols_hint, R.drawable.ic_tool_symbols) {
                host.openSymbols()
            },
            item(R.string.chrome_settings, R.string.chrome_settings_hint, R.drawable.ic_settings) {
                host.openSettings()
            },
            item(R.string.chrome_one_handed, R.string.chrome_one_handed_hint, R.drawable.ic_tool_one_handed) {
                host.closePanels()
                tools.use(ToolbarTool.ONE_HANDED)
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
                R.drawable.ic_tool_dictionary,
                R.string.chrome_dictionary_label
            ) { host.openDictionary() },
            item(
                R.string.chrome_edit_toolbar,
                R.string.chrome_edit_toolbar_hint,
                R.drawable.ic_tool_edit,
                R.string.chrome_edit_toolbar_label
            ) { toolbar.openEditor() },
            item(R.string.chrome_hide, R.string.chrome_hide_hint, R.drawable.ic_tool_hide) {
                host.closePanels()
                tools.use(ToolbarTool.HIDE)
            }
        )
        return before + panels + after
    }

    private fun text(id: Int): String = checkNotNull(context).getString(id)
}
