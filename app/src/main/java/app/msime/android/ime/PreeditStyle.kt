/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.engine.activeMode
import app.msime.android.engine.zhuyinActive
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class PreeditStyle(
    private val inlineStyle: String,
    private val labelStyle: String,
    private val keys: (String, String) -> String
) {
    fun inline(mode: Int, raw: String, preedit: String): String = when {
        mode == MsimeEngine.MODE_JAPANESE -> preedit
        inlineStyle == RAW && mode == MsimeEngine.MODE_CHINESE -> keys(raw, preedit)
        inlineStyle == EMPTY -> ""
        else -> preedit
    }

    fun label(mode: Int, preedit: String): String? =
        preedit.takeUnless { mode != MsimeEngine.MODE_JAPANESE && labelStyle == EMPTY }

    companion object {
        private const val RAW = "raw"
        private const val EMPTY = "empty"

        fun read(settings: SettingsStore, engine: () -> MsimeEngine? = { null }) = PreeditStyle(
            SettingKeys.AppearanceTsfPreeditStyle.read(
                settings.getString(
                    SettingKeys.AppearanceTsfPreeditStyle.STORAGE,
                    SettingKeys.AppearanceTsfPreeditStyle.DEFAULT
                )
            ),
            SettingKeys.AppearanceCandidateWindowPreeditStyle.read(
                settings.getString(
                    SettingKeys.AppearanceCandidateWindowPreeditStyle.STORAGE,
                    SettingKeys.AppearanceCandidateWindowPreeditStyle.DEFAULT
                )
            ),
            { raw, preedit ->
                val current = engine()
                val ownDisplay = current != null && (current.activeMode() != null || current.zhuyinActive())
                typedKeys(settings, ownDisplay, raw, preedit)
            }
        )
    }
}

private val GRID_KEYBOARDS = setOf(SettingsStore.KEYBOARD_9, SettingsStore.KEYBOARD_14, SettingsStore.KEYBOARD_18)

fun typedKeys(settings: SettingsStore, ownDisplay: Boolean, raw: String, preedit: String): String = when {
    ownDisplay -> preedit
    settings.keyboardType() in GRID_KEYBOARDS -> preedit.replace(" ", "")
    else -> withTypedCase(raw, preedit)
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
