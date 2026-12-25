/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import app.msime.android.keyboard.CandidateView
import app.msime.android.keyboard.ExpandedCandidateView

class ServiceHardwareSurface(
    private val service: InputMethodService,
    private val panels: PanelHost,
    private val loaded: () -> Boolean,
    private val candidates: () -> CandidateView?,
    private val expanded: () -> ExpandedCandidateView?,
    private val update: () -> Unit,
    private val close: () -> Unit,
    private val toolbar: (String) -> Unit,
    private val leaving: () -> Unit,
    private val switched: () -> Unit,
    private val toast: (String) -> Unit
) : HardwareInput.Surface {
    private var keyboard = keyboardOf(service.resources.configuration)

    var window: KeyboardWindow = ServiceKeyboardWindow(service)

    var keepingComposition = false
        private set

    override val engineReady: Boolean
        get() = loaded()
    override val panelOpen: Boolean
        get() = panels.surface.isPanel
    override val editorAttached: Boolean
        get() = service.currentInputConnection.let { it != null && it !== service.currentInputBinding?.connection }

    val keyboardAttached: Boolean
        get() {
            val config = service.resources.configuration
            return config.keyboard != Configuration.KEYBOARD_NOKEYS &&
                config.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
        }

    fun configurationChanged(next: Configuration, apply: () -> Unit) {
        val changed = keyboardOf(next)
        keepingComposition = changed != keyboard
        keyboard = changed
        apply()
        keepingComposition = false
    }

    override fun ensureShown(): Boolean {
        if (!window.shown) window.requestShow()
        return window.shown
    }

    override fun strip() = candidates()
    override fun grid() = expanded()
    override fun refresh() = update()
    override fun closePanel() = close()
    override fun toolbarAction(action: String) = toolbar(action)
    override fun leaveComposition() = leaving()
    override fun languageChanged() = switched()
    override fun notify(text: String) = toast(text)

    private fun keyboardOf(config: Configuration) = config.keyboard to config.hardKeyboardHidden
}
