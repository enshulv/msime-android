/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.ime

import app.msime.android.core.MsimeEngine
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

data class PreeditStyle(private val inlineStyle: String, private val labelStyle: String) {
    fun inline(mode: Int, raw: String, preedit: String): String = when {
        mode == MsimeEngine.MODE_JAPANESE -> preedit
        inlineStyle == RAW -> raw
        inlineStyle == EMPTY -> ""
        else -> preedit
    }

    fun label(mode: Int, preedit: String): String? =
        preedit.takeUnless { mode != MsimeEngine.MODE_JAPANESE && labelStyle == EMPTY }

    companion object {
        private const val RAW = "raw"
        private const val EMPTY = "empty"

        fun read(settings: SettingsStore) = PreeditStyle(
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
            )
        )
    }
}
