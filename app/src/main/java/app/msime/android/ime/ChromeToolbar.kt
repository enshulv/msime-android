/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.R
import app.msime.android.core.MsimeEngine
import app.msime.android.home.ToolbarSettingsActivity
import app.msime.android.keyboard.OneHanded
import app.msime.android.panels.ToolbarEditorView
import app.msime.android.panels.ToolbarOrder
import app.msime.android.panels.ToolbarRules
import app.msime.android.panels.ToolbarTool
import app.msime.android.panels.ToolbarView
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.ToolbarSettings
import app.msime.android.theme.ThemeManager

class ChromeToolbar(
    private val settings: ToolbarSettings,
    private val engine: () -> MsimeEngine,
    private val host: KeyboardChrome.Host,
    private val softKeys: () -> Boolean,
    private val oneHanded: ChromeOneHanded,
    private val use: (ToolbarTool) -> Unit
) {
    private class Views(root: View) {
        val panelRoot: View = root.findViewById(R.id.panel_root)
        val toolbar: ToolbarView = root.findViewById(R.id.toolbar)
        val editor: ToolbarEditorView = root.findViewById(R.id.toolbar_editor)
    }

    private val rules =
        ToolbarRules(SettingKeys.AndroidToolbarItems.DEFAULT, SettingKeys.AndroidToolbarItems.MAX_ITEMS)
    private var views: Views? = null

    fun attach(root: View) {
        val attached = Views(root)
        views = attached
        attached.toolbar.listener = object : ToolbarView.Listener {
            override fun onMenu() = host.openMenu()

            override fun onTool(tool: ToolbarTool) = use(tool)

            override fun onEdit() = openEditor()
        }
        attached.editor.listener = object : ToolbarEditorView.Listener {
            override fun onChanged(ids: List<String>) {
                settings.setToolbarItems(ids)
                show()
            }

            override fun onFull() {
                root.context.toast(root.context.getString(R.string.toolbar_full))
            }

            override fun onDone() {
                closeEditor()
            }
        }
    }

    fun show() {
        val current = views ?: return
        current.toolbar.show(
            order().tools,
            ThemeManager.keyboardPalette(current.toolbar.context).candidateText,
            if (oneHanded.mode == OneHanded.OFF) emptySet() else setOf(ToolbarTool.ONE_HANDED)
        )
    }

    fun openEditor() {
        val current = views ?: return
        if (!softKeys()) return current.editor.context.startScreen(ToolbarSettingsActivity::class.java)
        if (!host.ready()) return
        if (engine().composing()) {
            current.editor.context.toast(current.editor.context.getString(R.string.toolbar_edit_composing))
            return
        }
        host.closePanels()
        current.editor.show(order())
        current.panelRoot.visibility = View.INVISIBLE
        current.editor.visibility = View.VISIBLE
    }

    fun closeEditor(): Boolean {
        val current = views ?: return false
        if (current.editor.visibility != View.VISIBLE) return false
        current.editor.visibility = View.GONE
        current.panelRoot.visibility = View.VISIBLE
        return true
    }

    private fun order() = ToolbarOrder.of(settings.toolbarItems(), rules)
}
