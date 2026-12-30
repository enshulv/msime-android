/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class ShiftState(private val keeps: () -> Boolean, private val wantsCapital: () -> Boolean) {
    private var chosen: Boolean? = null
    private var automatic = false

    val active: Boolean get() = chosen ?: automatic

    val locked: Boolean get() = chosen == true && keeps()

    fun toggle() {
        chosen = !active
    }

    fun take(): Boolean {
        val capital = active
        if (!(chosen == true && keeps())) release()
        return capital
    }

    fun release() {
        chosen = null
        automatic = false
    }

    fun follow() {
        automatic = wantsCapital()
    }

    fun newField() {
        if (chosen == false) chosen = null
    }
}
