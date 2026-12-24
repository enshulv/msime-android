/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.keyboard.KeyPopup

class KeyMenus(private val popup: () -> KeyPopup?, private val anchor: () -> View?, private val actions: Actions) {
    class Actions(
        val chinese: () -> Boolean,
        val toggleLanguage: () -> Unit,
        val clipboard: () -> Unit,
        val emoji: () -> Unit,
        val symbols: () -> Unit,
        val hide: () -> Unit,
        val settings: () -> Unit,
        val dictionary: () -> Unit
    )

    fun space() = show(
        KeyPopup.MenuItem(if (actions.chinese()) "切换为英文" else "切换为中文", actions.toggleLanguage),
        KeyPopup.MenuItem("剪贴板", actions.clipboard),
        KeyPopup.MenuItem("表情", actions.emoji),
        KeyPopup.MenuItem("符号", actions.symbols),
        KeyPopup.MenuItem("收起键盘", actions.hide),
        KeyPopup.MenuItem("设置", actions.settings)
    )

    fun punctuation() = show(
        KeyPopup.MenuItem("表情", actions.emoji),
        KeyPopup.MenuItem("符号", actions.symbols),
        KeyPopup.MenuItem("剪贴板", actions.clipboard),
        KeyPopup.MenuItem("快捷短语", actions.dictionary)
    )

    fun symbols() = show(
        KeyPopup.MenuItem("符号", actions.symbols),
        KeyPopup.MenuItem("表情", actions.emoji),
        KeyPopup.MenuItem("剪贴板", actions.clipboard)
    )

    private fun show(vararg items: KeyPopup.MenuItem) {
        val target = popup() ?: return
        val view = anchor() ?: return
        target.showMenu(view, ArrayList(items.asList()))
    }
}
