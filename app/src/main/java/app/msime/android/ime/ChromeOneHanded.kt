/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.R
import app.msime.android.keyboard.OneHanded
import app.msime.android.keyboard.OneHandedFrame
import app.msime.android.settings.ToolbarSettings

class ChromeOneHanded(private val settings: ToolbarSettings, private val changed: () -> Unit) {
    private var frame: OneHandedFrame? = null

    val mode: OneHanded
        get() = OneHanded.of(settings.oneHanded())

    fun attach(root: View) {
        val frame: OneHandedFrame = root.findViewById(R.id.one_handed_frame)
        this.frame = frame
        frame.onChange = ::set
    }

    fun toggle() = set(mode.toggled())

    fun apply() {
        frame?.mode = mode
    }

    private fun set(next: OneHanded) {
        settings.setOneHanded(next.value)
        if (frame == null) return
        apply()
        changed()
    }
}
