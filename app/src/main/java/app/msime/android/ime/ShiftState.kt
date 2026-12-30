/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class ShiftState(private val keeps: () -> Boolean, private val wantsCapital: () -> Boolean) {
    private enum class Pressed { OFF, ONCE, LOCKED }

    private var pressed: Pressed? = null
    private var automatic = false

    val active: Boolean get() = pressed?.let { it != Pressed.OFF } ?: automatic

    val locked: Boolean get() = pressed == Pressed.LOCKED

    fun toggle() {
        pressed = when {
            !active -> if (keeps()) Pressed.LOCKED else Pressed.ONCE
            pressed == Pressed.ONCE -> Pressed.LOCKED
            else -> Pressed.OFF
        }
    }

    fun take(): Boolean {
        val capital = active
        if (!locked) release()
        return capital
    }

    fun release() {
        pressed = null
        automatic = false
    }

    fun follow() {
        automatic = wantsCapital()
    }

    fun startOver() {
        if (pressed == Pressed.OFF || !keeps()) pressed = null
    }
}
