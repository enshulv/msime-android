/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.settings

import android.content.Context
import app.msime.android.R

object LocalizedCatalog {
    private val english by lazy { SettingCatalog.entries.map(::inEnglish) }

    fun entries(context: Context): List<SettingEntry> =
        if (context.resources.getBoolean(R.bool.english_settings)) english else SettingCatalog.entries

    private fun inEnglish(entry: SettingEntry): SettingEntry {
        val names = SettingEnglish.names[entry.key] ?: return entry
        return entry.copy(
            title = names.title,
            section = names.section,
            summary = names.summary,
            synonyms = names.synonyms,
            notice = names.notice,
            control = named(entry.control, names)
        )
    }

    private fun named(control: SettingControl, names: SettingNames): SettingControl = when (control) {
        is SettingControl.Choice -> control.copy(labels = names.labels.ifEmpty { control.labels })
        is SettingControl.Range -> control.copy(labels = names.labels.ifEmpty { control.labels }, unit = names.unit)
        is SettingControl.Flags -> control.copy(labels = names.labels.ifEmpty { control.labels })
        is SettingControl.Selection -> control.copy(labels = names.labels.ifEmpty { control.labels })
        else -> control
    }
}
