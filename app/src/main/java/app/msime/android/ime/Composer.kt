/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class Composer(
    val composing: () -> Boolean,
    val preedit: () -> String,
    val space: () -> String,
    val commitRaw: () -> String,
    val whole: () -> Boolean = { false }
) {
    fun drain(): String {
        if (whole()) return if (composing()) commitRaw() else ""
        val committed = StringBuilder()
        var presses = 0
        while (composing() && presses++ < MAX_PRESSES) {
            val before = preedit()
            val text = space()
            committed.append(text)
            if (text.isEmpty() && preedit() == before) break
        }
        if (composing()) committed.append(commitRaw())
        return committed.toString()
    }

    private companion object {
        const val MAX_PRESSES = 64
    }
}
