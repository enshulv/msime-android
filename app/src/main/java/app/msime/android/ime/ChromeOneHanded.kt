/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.View
import android.view.ViewGroup
import app.msime.android.R
import app.msime.android.keyboard.OneHanded
import app.msime.android.keyboard.OneHandedFrame
import app.msime.android.settings.ToolbarSettings

class ChromeOneHanded(private val settings: ToolbarSettings, private val changed: () -> Unit) {
    private var frame: OneHandedFrame? = null
    private var chip: View? = null

    val mode: OneHanded
        get() = OneHanded.of(settings.oneHanded())

    fun attach(root: View) {
        val frame: OneHandedFrame = root.findViewById(R.id.one_handed_frame)
        this.frame = frame
        chip = root.findViewById(R.id.preedit_chip)
        frame.onChange = ::set
    }

    fun toggle() = set(mode.toggled())

    fun apply() {
        val frame = frame ?: return
        val chip = chip ?: return
        val current = mode
        frame.mode = current
        val metrics = frame.context.resources.displayMetrics
        val chipParams = chip.layoutParams as ViewGroup.MarginLayoutParams
        val column = current.keyColumn(metrics.widthPixels, metrics.density)
        chipParams.leftMargin = column.left
        chipParams.width = if (current == OneHanded.OFF) ViewGroup.LayoutParams.MATCH_PARENT else column.width
        chip.layoutParams = chipParams
    }

    private fun set(next: OneHanded) {
        settings.setOneHanded(next.value)
        if (frame == null) return
        apply()
        changed()
    }
}
