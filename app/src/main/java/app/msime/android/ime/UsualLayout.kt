/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.takesSemicolon
import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.read

private const val SCHEMA_JIS = 1

fun layoutFor(
    direct: Boolean,
    mode: Int,
    keyboardType: Int,
    zhuyin: Boolean,
    settings: SettingsStore,
    engine: MsimeEngine? = null
): KeyboardLayout {
    val chosen = layoutFor(direct, mode, keyboardType, zhuyin)
    if (!direct && chosen == KeyboardLayout.QWERTY && engine?.takesSemicolon() == true) {
        return KeyboardLayout.QWERTY_SEMICOLON
    }
    return if (chosen == KeyboardLayout.ROMAJI && jisKana(settings)) KeyboardLayout.JIS else chosen
}

fun jisKana(settings: SettingsStore): Boolean = SettingKeys.InputJapaneseSchema.read(
    settings.read(SettingKeys.InputJapaneseSchema)
) == SCHEMA_JIS

fun layoutFor(direct: Boolean, mode: Int, keyboardType: Int, zhuyin: Boolean): KeyboardLayout = when {
    direct -> KeyboardLayout.QWERTY
    mode == MsimeEngine.MODE_JAPANESE -> KeyboardLayout.ROMAJI
    keyboardType == SettingsStore.KEYBOARD_26 -> if (zhuyin) KeyboardLayout.ZHUYIN else KeyboardLayout.QWERTY
    keyboardType == SettingsStore.KEYBOARD_14 -> KeyboardLayout.FOURTEEN_KEY
    keyboardType == SettingsStore.KEYBOARD_18 -> KeyboardLayout.EIGHTEEN_KEY
    else -> KeyboardLayout.NINE_KEY
}
