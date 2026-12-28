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
        fun toggle(title: String, summary: String, tool: ToolbarTool) = MenuPanel.Item(title, summary) {
            tools.use(tool)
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
                tools.use(ToolbarTool.ONE_HANDED)
            },
            MenuPanel.Item(
                text(R.string.chrome_edit_toolbar),
                text(R.string.chrome_edit_toolbar_hint),
                toolbar::openEditor
            ),
            MenuPanel.Item(
                text(R.string.chrome_dictionary),
                text(R.string.chrome_dictionary_hint),
                host::openDictionary
            ),
            MenuPanel.Item(text(R.string.chrome_settings), text(R.string.chrome_settings_hint), host::openSettings),
            MenuPanel.Item(text(R.string.chrome_hide), text(R.string.chrome_hide_hint)) {
                host.closePanels()
                tools.use(ToolbarTool.HIDE)
            }
        )
        return before + panels + after
    }

    private fun text(id: Int): String = checkNotNull(context).getString(id)
}
