/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import android.os.Handler
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo

private const val FIRST_CHECK_MILLIS = 60L
private const val NEXT_CHECK_MILLIS = 16L

class ClearRecovery(
    private val sensitive: () -> Boolean,
    private val cursor: () -> Int?,
    private val handler: Handler,
    private val incomplete: () -> Unit
) : KeyboardFeature {
    private val watch = CursorWatch()
    private var held: Cleared? = null
    private var reported: Int? = null
    private var check: Runnable? = null

    val offered: Cleared? get() = held

    fun cleared(wiped: Wiped, earlier: Cleared?) {
        forget()
        val sweep = wiped.sweep
        if (sweep == null) {
            keep(wiped.spelling ?: return)
            later(FIRST_CHECK_MILLIS, ::settle)
            return
        }
        keep(sweep.removed()?.following(earlier))
        rest(0)
        later(FIRST_CHECK_MILLIS) { follow(sweep, earlier) }
    }

    fun confirm(arrived: () -> Boolean) = later(FIRST_CHECK_MILLIS) { if (arrived()) forget() }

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

    private fun keep(cleared: Cleared?) {
        held = cleared.takeUnless { sensitive() }
    }

    private fun follow(sweep: ClearSweep, earlier: Cleared?) {
        when (sweep.step()) {
            ClearSweep.Progress.MORE -> {
                if (held != null) keep(sweep.removed()?.following(earlier))
                later(NEXT_CHECK_MILLIS) { follow(sweep, earlier) }
            }

            ClearSweep.Progress.DONE -> settle()

            ClearSweep.Progress.STUCK -> {
                forget()
                incomplete()
            }

            ClearSweep.Progress.INTERRUPTED -> Unit
        }
    }

    private fun settle() {
        if (held != null) rest(cursor() ?: return)
    }

    private fun rest(position: Int) {
        watch.wrote(position)
        if (position == reported) watch.moved(position, position)
    }

    private fun later(millis: Long, action: () -> Unit) {
        check?.let(handler::removeCallbacks)
        val next = Runnable(action)
        check = next
        handler.postDelayed(next, millis)
    }

    private fun forget() {
        check?.let(handler::removeCallbacks)
        check = null
        held = null
        watch.clear()
    }
}
