/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

object SwipeSymbols {
    @Suppress("UNUSED_PARAMETER")
    fun symbolFor(key: KeyboardLayouts.Key, swipe: Int, symbolSwipe: Int?, composing: Boolean): String? {
        if (!key.code.startsWith("letter:") || swipe != symbolSwipe) return null
        return key.subLabel.ifEmpty { null }
    }
}
