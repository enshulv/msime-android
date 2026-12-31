/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.view.KeyEvent

data class KeyChord(val shift: Boolean, val keyCode: Int) {
    fun text(): String {
        val name = names.entries.first { it.value == keyCode }.key
        return if (shift) "$CTRL+$SHIFT+$name" else "$CTRL+$name"
    }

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

        fun caps(text: String): List<String> = text.split('+').filter { it.isNotEmpty() }.map { part ->
            symbols[part] ?: part.removePrefix("Key").removePrefix("Digit")
        }

        private val symbols = mapOf(
            "Period" to ".",
            "Comma" to ",",
            "Slash" to "/",
            "Backslash" to "\\",
            "Semicolon" to ";",
            "Quote" to "'",
            "BracketLeft" to "[",
            "BracketRight" to "]",
            "Minus" to "-",
            "Equal" to "=",
            "Backquote" to "`"
        )

        fun characterSet() = KeyChord(true, KeyEvent.KEYCODE_F)

        fun japanese() = KeyChord(true, KeyEvent.KEYCODE_R)

        fun conflicts(settings: SettingsStore, proposed: Pair<String, Any>? = null): List<Pair<String, String>> {
            fun text(setting: StringSetting) =
                if (proposed?.first == setting.storage) proposed.second as String else settings.read(setting).orEmpty()

            fun on(setting: BooleanSetting) =
                if (proposed?.first == setting.storage) proposed.second as Boolean else settings.read(setting)

            fun configured(setting: StringSetting) = parse(text(setting))?.let { setting.storage to it }

            fun fixed(setting: BooleanSetting, chord: KeyChord) = if (on(setting)) setting.storage to chord else null

            val bound = listOfNotNull(
                configured(SettingKeys.KeybindingsToggleEnglishCandidates),
                configured(SettingKeys.KeybindingsToggleFullWidth),
                configured(SettingKeys.KeybindingsTogglePunctuation),
                fixed(
                    SettingKeys.KeybindingsToggleCharacterSetCtrlShiftF,
                    characterSet()
                ),
                fixed(
                    SettingKeys.KeybindingsToggleJapaneseCtrlShiftR,
                    japanese()
                )
            )
            return bound.indices.flatMap { first ->
                (first + 1 until bound.size)
                    .filter { bound[it].second == bound[first].second }
                    .map { bound[first].first to bound[it].first }
            }
        }
    }
}
