/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore
import app.msime.android.settings.choose
import app.msime.android.settings.read

data class PreeditStyle(private val inlineStyle: String, private val labelStyle: String) {
    fun inline(mode: Int, raw: String, preedit: String): String = when {
        mode == MsimeEngine.MODE_JAPANESE -> preedit
        inlineStyle == RAW && mode == MsimeEngine.MODE_CHINESE -> raw
        inlineStyle == EMPTY -> ""
        else -> preedit
    }

    fun label(mode: Int, preedit: String): String? =
        preedit.takeUnless { mode != MsimeEngine.MODE_JAPANESE && labelStyle == EMPTY }

    companion object {
        private const val RAW = "raw"
        private const val EMPTY = "empty"

        fun read(settings: SettingsStore) = PreeditStyle(
            settings.choose(SettingKeys.AppearanceTsfPreeditStyle),
            settings.choose(SettingKeys.AppearanceCandidateWindowPreeditStyle)
        )
    }
}

internal val GRID_KEYBOARDS = setOf(SettingsStore.KEYBOARD_9, SettingsStore.KEYBOARD_14, SettingsStore.KEYBOARD_18)

fun typedKeys(settings: SettingsStore, ownDisplay: Boolean, raw: String, preedit: String): String = when {
    ownDisplay -> preedit
    settings.keyboardType() in GRID_KEYBOARDS -> withTypedSeparators(raw, preedit)
    else -> withTypedCase(raw, preedit)
}

private const val SEPARATOR = '\''

private fun withTypedSeparators(raw: String, preedit: String): String {
    val typedAfter = HashSet<Int>()
    var typed = 0
    for (key in raw) {
        if (key == SEPARATOR) typedAfter.add(typed) else typed++
    }
    var shown = 0
    return buildString {
        for (letter in preedit) {
            if (letter == ' ' || (letter == SEPARATOR && shown !in typedAfter)) continue
            append(letter)
            if (letter != SEPARATOR) shown++
        }
    }
}

private fun withTypedCase(raw: String, preedit: String): String {
    var from = 0
    return buildString {
        for (key in raw) {
            val at = preedit.indexOf(key, from, ignoreCase = true)
            if (at < 0) {
                append(key)
            } else {
                append(preedit[at])
                from = at + 1
            }
        }
    }
}
