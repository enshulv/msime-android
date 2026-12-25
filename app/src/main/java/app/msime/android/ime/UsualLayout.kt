/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.keyboard.KeyboardLayout
import app.msime.android.settings.SettingsStore

fun usualLayout(direct: Boolean, keyboardType: Int, chineseScheme: Int): KeyboardLayout = when {
    direct -> KeyboardLayout.QWERTY
    keyboardType != SettingsStore.KEYBOARD_26 -> KeyboardLayout.NINE_KEY
    chineseScheme == SettingsStore.SCHEME_ZHUYIN -> KeyboardLayout.ZHUYIN
    else -> KeyboardLayout.QWERTY
}
