/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.keyboard

object SwipeSymbols {
    fun symbolFor(key: KeyboardLayouts.Key, swipe: Int, symbolSwipe: Int?, composingChinese: Boolean): String? {
        if (composingChinese || swipe != symbolSwipe || !key.code.startsWith("letter:")) return null
        return key.subLabel.ifEmpty { null }
    }
}
