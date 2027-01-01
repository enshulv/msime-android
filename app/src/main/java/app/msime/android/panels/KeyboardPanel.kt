/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.view.KeyEvent
import android.view.View
import app.msime.android.R

interface KeyboardPanel {
    interface Actions {
        fun refresh()

        fun commit(text: String)

        fun close()

        fun returnToLetters() = close()

        fun delete()

        fun punctuate(ascii: Char) = commit(ascii.toString())

        fun space()

        fun enter()

        fun paste(text: String)
    }

    val title: String
    val description: String
    val icon: Int get() = R.drawable.ic_grid_4
    val view: View

    val listedInMenu: Boolean get() = true

    val coversTopRow: Boolean get() = false

    val addedHeightDp: Int get() = 0

    fun available(): Boolean = true

    fun opened(actions: Actions) {}

    fun closed() {}

    fun candidates(): List<String> = emptyList()

    fun picked(index: Int) {}

    fun key(event: KeyEvent): Boolean = false

    fun backspace(): Boolean = false

    fun marksChanged() {}
}
