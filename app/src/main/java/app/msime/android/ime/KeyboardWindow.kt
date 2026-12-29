/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.inputmethodservice.InputMethodService

interface KeyboardWindow {
    val shown: Boolean
    fun requestShow()
}

class ServiceKeyboardWindow(private val service: InputMethodService) : KeyboardWindow {
    override val shown: Boolean
        get() = service.isInputViewShown

    override fun requestShow() {
        service.requestShowSelf(0)
        service.showWindow(true)
    }
}
