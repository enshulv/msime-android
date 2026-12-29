/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

object SwipeSymbols {
    fun symbolFor(key: KeyboardLayouts.Key, swipe: Int, symbolSwipe: Int?): String? {
        if (swipe != symbolSwipe || key.action !is KeyAction.Letter) return null
        return key.subLabel.ifEmpty { null }
    }
}
