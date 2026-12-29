/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo

class ClearRecovery(private val sensitive: () -> Boolean, private val cursor: () -> Int?) : KeyboardFeature {
    private val watch = CursorWatch()
    private var held: Cleared? = null
    private var reported: Int? = null

    val offered: Cleared? get() = held

    fun cursorNow(): Int? = cursor()

    fun keep(cleared: Cleared, cursorBefore: Int?) {
        forget()
        if (sensitive()) return
        held = cleared
        val rests = cursor() ?: return
        watch.wrote(rests)
        if (rests == cursorBefore || rests == reported) watch.moved(rests, rests)
    }

    fun take(): Cleared? = held.also { forget() }

    override fun selectionChanged(start: Int, end: Int, composingStart: Int, composingEnd: Int) {
        reported = start.takeIf { it == end }
        if (watch.moved(start, end)) forget()
    }

    override fun inputStarted(info: EditorInfo?, restarting: Boolean) {
        reported = null
        forget()
    }

    override fun inputViewFinished() = forget()

    override fun wrote(text: String) = forget()

    override fun key(event: KeyEvent): Boolean {
        forget()
        return false
    }

    override fun destroyed() = forget()

    private fun forget() {
        held = null
        watch.clear()
    }
}
