/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.inputmethodservice.InputMethodService
import android.view.View
import android.view.Window

abstract class FullScreenInputService : InputMethodService() {
    override fun setInputView(view: View) {
        super.setInputView(view)
        WindowInsetsRules.prepareForTyping(window?.window, view)
    }

    override fun onConfigureWindow(win: Window, isFullscreen: Boolean, isCandidatesOnly: Boolean) {
        WindowInsetsRules.fillScreen(win)
    }
}
