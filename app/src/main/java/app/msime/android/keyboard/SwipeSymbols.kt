/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

object SwipeSymbols {
    fun symbolFor(key: KeyboardLayouts.Key, swipe: Int, symbolSwipe: Int?): String? {
        if (swipe != symbolSwipe || key.action !is KeyAction.Letter) return null
        return key.subLabel.ifEmpty { null }
    }
}
