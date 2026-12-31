/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import app.msime.android.R
import app.msime.android.keyboard.OneHanded
import app.msime.android.keyboard.OneHandedFrame
import app.msime.android.keyboard.SpellingRow
import app.msime.android.settings.ToolbarSettings

class ChromeOneHanded(private val settings: ToolbarSettings, private val changed: () -> Unit) {
    private var frame: OneHandedFrame? = null
    private var spelling: SpellingRow? = null

    val mode: OneHanded
        get() = OneHanded.of(settings.oneHanded())

    fun attach(root: View) {
        val frame: OneHandedFrame = root.findViewById(R.id.one_handed_frame)
        this.frame = frame
        spelling = root.findViewById(R.id.spelling_row)
        frame.onChange = ::set
    }

    fun toggle() = set(mode.toggled())

    fun apply() {
        frame?.mode = mode
        spelling?.mode = mode
    }

    private fun set(next: OneHanded) {
        settings.setOneHanded(next.value)
        if (frame == null) return
        apply()
        changed()
    }
}
