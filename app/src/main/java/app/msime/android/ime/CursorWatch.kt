/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

class CursorWatch {
    private var expected: Int? = null
    private var arrived = false

    fun wrote(cursor: Int?) {
        arrived = arrived && cursor != null && cursor == expected
        expected = cursor
    }

    fun restsAt(cursor: Int?): Boolean = cursor != null && cursor == expected

    fun clear() = wrote(null)

    fun selects(start: Int, end: Int): Boolean {
        val cursor = expected ?: return false
        return arrived && start != end && cursor in minOf(start, end)..maxOf(start, end)
    }

    fun moved(start: Int, end: Int): Boolean {
        val cursor = expected ?: return false
        if (start == cursor && end == cursor) {
            arrived = true
            return false
        }
        if (!arrived) return false
        clear()
        return true
    }
}
