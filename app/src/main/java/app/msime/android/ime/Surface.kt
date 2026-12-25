/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.panels.KeyboardPanel

sealed interface Surface {
    data object Keyboard : Surface

    data class Expanded(val over: KeyboardPanel?) : Surface

    data object Menu : Surface

    data object Symbols : Surface

    data object Emoji : Surface

    data object Clipboard : Surface

    data class Custom(val panel: KeyboardPanel) : Surface

    val custom: KeyboardPanel?
        get() = when (this) {
            is Custom -> panel
            is Expanded -> over
            else -> null
        }

    val isPanel: Boolean
        get() = this != Keyboard && this !is Expanded

    fun settle(composing: Boolean): Surface = when {
        this !is Expanded -> this
        over == null -> if (composing) this else Keyboard
        over.candidates().isEmpty() -> Custom(over)
        else -> this
    }

    fun shown(composing: Boolean, ready: Boolean): Shown = when {
        !ready -> Shown(candidateBar = true, keyboard = true)

        this is Expanded -> Shown(toolbar = true, expanded = true)

        isPanel -> {
            val listed = custom?.candidates()?.isNotEmpty() == true
            Shown(toolbar = !listed, candidateBar = listed, panel = this)
        }

        else -> Shown(toolbar = !composing, candidateBar = composing, preedit = composing, keyboard = true)
    }
}

data class Shown(
    val toolbar: Boolean = false,
    val candidateBar: Boolean = false,
    val preedit: Boolean = false,
    val keyboard: Boolean = false,
    val expanded: Boolean = false,
    val panel: Surface? = null
)
