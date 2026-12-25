/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.view.KeyEvent

data class KeyChord(val shift: Boolean, val keyCode: Int) {
    companion object {
        private const val CTRL = "Ctrl"
        private const val SHIFT = "Shift"

        private val names: Map<String, Int> = buildMap {
            ('A'..'Z').forEach { put("Key$it", KeyEvent.KEYCODE_A + (it - 'A')) }
            ('0'..'9').forEach { put("Digit$it", KeyEvent.KEYCODE_0 + (it - '0')) }
            put("Space", KeyEvent.KEYCODE_SPACE)
            put("Period", KeyEvent.KEYCODE_PERIOD)
            put("Comma", KeyEvent.KEYCODE_COMMA)
            put("Slash", KeyEvent.KEYCODE_SLASH)
            put("Backslash", KeyEvent.KEYCODE_BACKSLASH)
            put("Semicolon", KeyEvent.KEYCODE_SEMICOLON)
            put("Quote", KeyEvent.KEYCODE_APOSTROPHE)
            put("BracketLeft", KeyEvent.KEYCODE_LEFT_BRACKET)
            put("BracketRight", KeyEvent.KEYCODE_RIGHT_BRACKET)
            put("Minus", KeyEvent.KEYCODE_MINUS)
            put("Equal", KeyEvent.KEYCODE_EQUALS)
            put("Backquote", KeyEvent.KEYCODE_GRAVE)
        }

        fun parse(text: String): KeyChord? {
            val parts = text.split('+')
            if (parts.size !in 2..3 || parts[0] != CTRL) return null
            val shift = parts.size == 3
            if (shift && parts[1] != SHIFT) return null
            val keyCode = names[parts.last()] ?: return null
            if (!shift && keyCode == KeyEvent.KEYCODE_SPACE) return null
            return KeyChord(shift, keyCode)
        }

        fun characterSet() = KeyChord(true, KeyEvent.KEYCODE_F)

        fun japanese() = KeyChord(true, KeyEvent.KEYCODE_R)
    }
}
