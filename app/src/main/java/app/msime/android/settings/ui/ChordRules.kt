/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings.ui

import android.content.Context
import app.msime.android.R
import app.msime.android.settings.KeyChord
import app.msime.android.settings.LocalizedCatalog
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

object ChordRules {
    private val bound = listOf(
        SettingKeys.KeybindingsToggleEnglishCandidates.KEY,
        SettingKeys.KeybindingsToggleFullWidth.KEY,
        SettingKeys.KeybindingsTogglePunctuation.KEY,
        SettingKeys.KeybindingsToggleCharacterSetCtrlShiftF.KEY,
        SettingKeys.KeybindingsToggleJapaneseCtrlShiftR.KEY
    )

    fun rules(context: Context, dialogs: Dialogs): Map<String, WriteRule> = bound.associateWith { key ->
        val entry = LocalizedCatalog.entries(context).first { it.key == key }
        WriteRule { value, revert, apply ->
            val clashes = KeyChord.conflicts(SettingsStore(context), entry.storage to value)
            val other = clashes.firstNotNullOfOrNull { (first, second) ->
                when (entry.storage) {
                    first -> second
                    second -> first
                    else -> null
                }
            }
            if (other == null) {
                apply()
            } else {
                revert()
                val title = LocalizedCatalog.entries(context).first { it.storage == other }.title
                dialogs.message(entry.title, context.getString(R.string.shortcut_taken, title))
            }
        }
    }
}
