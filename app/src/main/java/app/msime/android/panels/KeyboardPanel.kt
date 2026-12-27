/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.panels

import android.view.KeyEvent
import android.view.View

interface KeyboardPanel {
    interface Actions {
        fun refresh()

        fun commit(text: String)

        fun close()

        fun delete()

        fun space()

        fun enter()

        fun paste(text: String)
    }

    val title: String
    val description: String
    val view: View

    val listedInMenu: Boolean get() = true

    val asTallAsKeyboard: Boolean get() = true

    val leastHeight: Int get() = 0

    fun available(): Boolean = true

    fun opened(actions: Actions) {}

    fun closed() {}

    fun candidates(): List<String> = emptyList()

    fun picked(index: Int) {}

    fun key(event: KeyEvent): Boolean = false

    fun backspace(): Boolean = false

    fun marksChanged() {}
}
