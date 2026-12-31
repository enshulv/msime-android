/*
 * SPDX-License-Identifier: GPL-3.0-only
 * SPDX-FileCopyrightText: Copyright 2025-2026 msime-android contributors
 */
package app.msime.android.home

import android.content.Context
import app.msime.android.R
import app.msime.android.data.custom.helpcodeTables
import app.msime.android.settings.CustomSchemeChoice
import app.msime.android.settings.HelpcodeUse
import app.msime.android.settings.SettingKeys
import app.msime.android.settings.SettingsStore

class HelpcodeTableChoice(private val context: Context) {
    private val choice = CustomSchemeChoice(SettingsStore(context))
    private val library = helpcodeTables(context.filesDir)

    fun all(): List<Pair<String, String>> {
        val labels = context.resources.getStringArray(R.array.custom_builtin_tables)
        val builtin = SettingKeys.HelpcodeQuanpinHelpcodeSchema.VALUES - CustomSchemeChoice.WITHDRAWN_TABLES.toSet()
        return builtin.zip(labels) + library.list().map { CustomSchemeChoice.PREFIX + it.name to it.displayName }
    }

    fun current(use: HelpcodeUse): Int = choice.tableName(use).let { name -> all().indexOfFirst { it.first == name } }

    fun label(use: HelpcodeUse): String = all().getOrNull(current(use))?.second ?: unavailable(choice.table(use))

    fun use(use: HelpcodeUse, index: Int) = choice.useTable(use, all()[index].first)

    private fun unavailable(stored: String): String {
        val withdrawn = CustomSchemeChoice.WITHDRAWN_TABLES.indexOf(stored)
        if (withdrawn < 0) return context.getString(R.string.custom_table_missing)
        val label = context.resources.getStringArray(R.array.custom_withdrawn_tables)[withdrawn]
        return context.getString(R.string.custom_table_withdrawn, label, "$stored.txt")
    }
}
